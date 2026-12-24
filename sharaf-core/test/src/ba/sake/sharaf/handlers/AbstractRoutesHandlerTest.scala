package ba.sake.sharaf.handlers

import java.io.{ByteArrayInputStream, InputStream}
import java.nio.file.Files
import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.AtomicInteger
import sttp.model.{HeaderNames, Method, StatusCode}
import ba.sake.querson.QueryStringRW
import ba.sake.tupson.*
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.ProblemDetails

abstract class AbstractRoutesHandlerTest extends munit.FunSuite with ServerFixture {
  import AbstractRoutesHandlerTest.*
  import TypedPath.*

  private val deleted = AtomicInteger(0)
  private val Search = root / "search" ? query[SearchQuery]

  private val cars = Routes {
    case GET -> Path("cars") => Response.withBody("all cars").settingHeader("X-Cars", "2")
    case DELETE -> Path("cars", param[Int](id)) =>
      deleted.incrementAndGet()
      Response.withBody(s"deleted $id")
    case GET -> Path("cars", param[Int](id)) => Response.withBody(s"car $id")
    case GET -> Search(search)               => Response.withBody(search.q)
    case HEAD -> Path("explicit")            => Response.settingHeader("X-Route", "head")
    case GET -> Path("explicit")             => Response.withBody("get").settingHeader("X-Route", "get")
  }
  private val newCars = Routes {
    case POST -> Path("cars")   => Response.withBody("created")
    case POST -> Path("upload") => Response.withBody("uploaded")
  }
  private val routes = Routes.merge(Seq(cars, newCars))

  private def withRoutes(
      mapper: ExceptionMapper = ExceptionMapper.default,
      notFoundHandler: SharafHandler = SharafHandler.DefaultNotFoundHandler
  )(check: String => Unit): Unit =
    withHandler(SharafHandler.exceptions(SharafHandler.routes(routes, notFoundHandler), mapper))(check)

  private def send(method: Method, url: String) =
    request.method(method, sttp.model.Uri.unsafeParse(url)).send(httpBackend)

  test("a matching route is used as usual") {
    withRoutes() { base =>
      assertEquals(send(Method.GET, s"$base/cars").body, "all cars")
      assertEquals(send(Method.POST, s"$base/cars").body, "created")
    }
  }

  test("a path that exists only for other methods is a 405 with their names, also from merged routes") {
    withRoutes() { base =>
      val res = send(Method.PUT, s"$base/cars")
      assertEquals(res.code, StatusCode.MethodNotAllowed)
      assertEquals(res.header(HeaderNames.Allow), Some("GET, POST, HEAD"))
      assertEquals(res.body, "Method PUT is not allowed")
    }
  }

  test("finding the allowed methods does not run the routes") {
    withRoutes() { base =>
      val before = deleted.get()
      assertEquals(send(Method.PUT, s"$base/cars/1").header(HeaderNames.Allow), Some("GET, DELETE, HEAD"))
      assertEquals(deleted.get(), before)
    }
  }

  test("a path that no route matches is a 404") {
    withRoutes() { base =>
      for (method, path) <- Seq(Method.GET -> "nope", Method.POST -> "nope", Method.PUT -> "cars/abc") do {
        val res = send(method, s"$base/$path")
        assertEquals(res.code, StatusCode.NotFound, path)
        assertEquals(res.header(HeaderNames.Allow), None, path)
      }
      assertEquals(send(Method.HEAD, s"$base/nope").code, StatusCode.NotFound)
    }
  }

  test("a TypedPath whose query is missing is still an existing path") {
    withRoutes() { base =>
      val res = send(Method.POST, s"$base/search")
      assertEquals(res.code, StatusCode.MethodNotAllowed)
      assertEquals(res.header(HeaderNames.Allow), Some("GET, HEAD"))
      assertEquals(send(Method.GET, s"$base/search").code, StatusCode.BadRequest)
      assertEquals(send(Method.HEAD, s"$base/search").code, StatusCode.BadRequest)
    }
  }

  test("HEAD is answered by the GET route, without a body") {
    withRoutes() { base =>
      val res = send(Method.HEAD, s"$base/cars")
      assertEquals(res.code, StatusCode.Ok)
      assertEquals(res.header("X-Cars"), Some("2"))
      assertEquals(res.header(HeaderNames.ContentType), Some("text/plain; charset=utf-8"))
      assertEquals(res.body, "")
    }
  }

  test("a HEAD route is preferred to the GET route") {
    withRoutes() { base =>
      assertEquals(send(Method.HEAD, s"$base/explicit").header("X-Route"), Some("head"))
    }
  }

  for (name, path) <- Seq("GET route" -> "get", "HEAD route" -> "head", "route for both" -> "both") do {
    test(s"HEAD closes a streamed body from a $name") {
      val closed = CountDownLatch(1)
      def stream = Response
        .withBody[InputStream](new ByteArrayInputStream("abc".getBytes) {
          override def close(): Unit = closed.countDown()
        })
        .settingHeader(HeaderNames.ContentLength, "3")
      val streaming = Routes {
        case GET -> Path("get")           => stream
        case HEAD -> Path("head")         => stream
        case (GET | HEAD) -> Path("both") => stream
      }
      withHandler(SharafHandler.routes(streaming)) { base =>
        val res = send(Method.HEAD, s"$base/$path")
        assertEquals(res.code, StatusCode.Ok)
        assertEquals(res.header(HeaderNames.ContentLength), Some("3"))
        assertEquals(res.header(HeaderNames.ContentType), Some("application/octet-stream"))
        assert(closed.await(2, TimeUnit.SECONDS), "the stream was not closed")
      }
    }

    test(s"HEAD stops an event stream from a $name and returns its headers") {
      val stopped = CountDownLatch(1)
      def sender = Response.withBody(SseSender().onError(_ => stopped.countDown()))
      val events = Routes {
        case GET -> Path("get")           => sender
        case HEAD -> Path("head")         => sender
        case (GET | HEAD) -> Path("both") => sender
      }
      withHandler(SharafHandler.routes(events)) { base =>
        val res = send(Method.HEAD, s"$base/$path")
        assertEquals(res.code, StatusCode.Ok)
        assertEquals(res.header(HeaderNames.ContentType), Some("text/event-stream"))
        assertNotEquals(res.header(HeaderNames.ContentLength), Some("0"))
        assert(stopped.await(2, TimeUnit.SECONDS), "the sender was not stopped")
      }
    }
  }

  test("HEAD closes the values of a JSON stream without reading them") {
    val closed = CountDownLatch(1)
    val reads = AtomicInteger(0)
    val streaming = Routes { case GET -> Path("json") =>
      val values = new Iterator[Int] with AutoCloseable {
        override def hasNext: Boolean = reads.get() < 3
        override def next(): Int = reads.incrementAndGet()
        override def close(): Unit = closed.countDown()
      }
      Response.withBody(JsonStreamResponse.array(values))
    }
    withHandler(SharafHandler.routes(streaming)) { base =>
      val res = send(Method.HEAD, s"$base/json")
      assertEquals(res.code, StatusCode.Ok)
      assertEquals(res.header(HeaderNames.ContentType), Some("application/json; charset=utf-8"))
      assert(closed.await(2, TimeUnit.SECONDS), "the values were not closed")
      assertEquals(reads.get(), 0)
    }
  }

  test("the JSON mapper returns problem details with the Allow header") {
    withRoutes(ExceptionMapper.json) { base =>
      val res = send(Method.PUT, s"$base/cars")
      assertEquals(res.code, StatusCode.MethodNotAllowed)
      assertEquals(res.header(HeaderNames.Allow), Some("GET, POST, HEAD"))
      assertEquals(
        res.body.parseJson[ProblemDetails],
        ProblemDetails(405, "Method Not Allowed", "Method PUT is not allowed")
      )
    }
  }

  test("static files behind the routes are served before a 405") {
    val dir = Files.createTempDirectory("sharaf-methods")
    val file = Files.writeString(dir.resolve("upload"), "static upload")
    try
      withRoutes(notFoundHandler = SharafHandler.files(dir)) { base =>
        assertEquals(send(Method.GET, s"$base/upload").body, "static upload")
        assertEquals(send(Method.PUT, s"$base/upload").header(HeaderNames.Allow), Some("POST"))
        assertEquals(send(Method.PUT, s"$base/cars").header(HeaderNames.Allow), Some("GET, POST, HEAD"))
      }
    finally {
      Files.deleteIfExists(file)
      Files.deleteIfExists(dir)
    }
  }
}

object AbstractRoutesHandlerTest {
  case class SearchQuery(q: String) derives QueryStringRW
}
