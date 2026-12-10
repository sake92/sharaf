package ba.sake.sharaf.handlers

import java.time.Duration
import java.util.concurrent.{CountDownLatch, Executors, TimeUnit}
import sttp.client4.quick.*
import ba.sake.sharaf.*

abstract class AbstractSessionHandlerTest extends munit.FunSuite with ServerFixture {

  val routes = Routes {
    case GET -> Path("getopt-session-value") =>
      val value = Session.current.getOpt[String]("key1")
      Response.withBody(value.getOrElse("not found"))
    case GET -> Path("get-session-value") =>
      val value = Session.current.get[String]("key1")
      Response.withBody(value)
    case GET -> Path("set-session-value", value) =>
      Session.current.set("key1", value)
      Response.default
    case GET -> Path("invalidate-session") =>
      Session.current.invalidate()
      Response.default
    case GET -> Path("invalidate-and-fail") =>
      Session.current.invalidate()
      throw RuntimeException("expected failure")
    case GET -> Path("regenerate-session") =>
      Session.current.regenerate()
      Response.default
    case GET -> Path("session-id") =>
      Response.withBody(Session.current.id)
    case GET -> Path("flash-set", message) =>
      Flash.set("info", message)
      Response.default
    case GET -> Path("flash-get") =>
      // read twice: messages stay readable for the whole request
      val first = Flash.get("info")
      val second = Flash.get("info")
      Response.withBody(s"${first.getOrElse("none")},${second.getOrElse("none")}")
    case GET -> Path("regenerate-and-flash", message) =>
      Session.current.regenerate()
      Flash.set("info", message)
      Response.default
    case GET -> Path("flash-set-and-get", message) =>
      Flash.set("info", message)
      Response.withBody(Flash.get("info").getOrElse("none"))
    case GET -> Path("flash-get-and-set", message) =>
      val previous = Flash.get("info")
      Flash.set("info", message)
      Response.withBody(previous.getOrElse("none"))
  }

  private final class StatefulClient(baseUrl: String) {
    private val template = request
    private var sessionCookie: Option[String] = None

    def send(path: String): String = {
      // Build URL with separate path segments to avoid encoding slashes
      val fullUrl = path.split("/").foldLeft(uri"$baseUrl")(_.addPath(_))
      val request = sessionCookie
        .fold(template.get(fullUrl)) { cookieHeader =>
          template.get(fullUrl).header("Cookie", cookieHeader)
        }
      val response = request.send(httpBackend)
      response.header("Set-Cookie").foreach { setCookieHeader =>
        val cookiePair = setCookieHeader
          .split(";", 2)
          .headOption
          .map(_.trim)
          .filter(_.contains("="))
          .getOrElse(throw RuntimeException(s"Malformed Set-Cookie header: $setCookieHeader"))
        sessionCookie = Some(cookiePair)
      }
      response.body
    }
  }

  private def withStatefulClient(check: StatefulClient => Unit): Unit = {
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), config = SessionConfig.default.withSecure(false))
    withHandler(handler)(base => check(new StatefulClient(base)))
  }

  test("getOpt returns 'not found' when key is absent") {
    withStatefulClient { client =>
      assertEquals(client.send("getopt-session-value"), "not found")
    }
  }

  test("set then get session value across requests") {
    withStatefulClient { client =>
      client.send("getopt-session-value")
      client.send("set-session-value/value1")
      val body = client.send("get-session-value")
      assertEquals(body, "value1")
    }
  }

  test("invalidate clears session data") {
    withStatefulClient { client =>
      client.send("set-session-value/value1")
      client.send("get-session-value")
      client.send("invalidate-session")
      val body = client.send("getopt-session-value")
      assertEquals(body, "not found")
    }
  }

  test("invalidation removes the cookie at its configured path") {
    val config = SessionConfig.default.withSecure(false).withCookiePath("/account")
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), config = config)
    withHandler(handler) { base =>
      val id = request.get(uri"$base/session-id").send(httpBackend).body
      val response = request.get(uri"$base/invalidate-session").header("Cookie", s"SESSION=$id").send(httpBackend)
      val cookie = response.header("Set-Cookie").getOrElse(fail("Missing Set-Cookie"))
      assert(cookie.contains("Path=/account"), cookie)
    }
  }

  test("a request that stores nothing creates no session and gets no cookie") {
    val store = CountingStore()
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), store = Some(store))
    withHandler(handler) { base =>
      for path <- Seq("getopt-session-value", "flash-get", "invalidate-session", "regenerate-session") do
        val response = request.get(uri"$base/$path").send(httpBackend)
        assertEquals(response.header("Set-Cookie"), None, path)
      assertEquals(store.created, 0)
    }
  }

  test("setting a value creates the session and sets its cookie") {
    val store = CountingStore()
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), store = Some(store))
    withHandler(handler) { base =>
      val response = request.get(uri"$base/set-session-value/abc").send(httpBackend)
      val cookie = response.header("Set-Cookie").getOrElse(fail("Missing Set-Cookie"))
      assert(cookie.startsWith("SESSION="), cookie)
      assertEquals(store.created, 1)
      val id = cookie.stripPrefix("SESSION=").takeWhile(_ != ';')
      val value = request.get(uri"$base/getopt-session-value").header("Cookie", s"SESSION=$id").send(httpBackend)
      assertEquals(value.body, "abc")
    }
  }

  test("a cookie naming no valid session is cleared when no session is created") {
    val store = CountingStore()
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), store = Some(store))
    withHandler(handler) { base =>
      val response = request.get(uri"$base/getopt-session-value").header("Cookie", "SESSION=unknown").send(httpBackend)
      val cookie = response.header("Set-Cookie").getOrElse(fail("Missing Set-Cookie"))
      assert(cookie.startsWith("SESSION=;"), cookie)
      assert(cookie.contains("Expires=Thu, 01 Jan 1970"), cookie)
      assertEquals(store.created, 0)
    }
  }

  test("invalidation deletes the stored session when the handler fails") {
    val store = InMemorySessionStore(SessionConfig.default)
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), store = Some(store))
    withHandler(SharafHandler.exceptions(handler)) { base =>
      val initial = request.get(uri"$base/session-id").send(httpBackend)
      val id = initial.body
      assert(store.load(id).nonEmpty)
      request.get(uri"$base/invalidate-and-fail").header("Cookie", s"SESSION=$id").send(httpBackend)
      assertEquals(store.load(id), None)
    }
  }

  test("a flash message is deleted after the request that reads it") {
    withStatefulClient { client =>
      client.send("flash-set/saved")
      assertEquals(client.send("flash-get"), "saved,saved")
      assertEquals(client.send("flash-get"), "none,none")
    }
  }

  test("a request can read the previous message and set a new one") {
    withStatefulClient { client =>
      assertEquals(client.send("flash-get-and-set/first"), "none")
      assertEquals(client.send("flash-get-and-set/second"), "first")
      assertEquals(client.send("flash-get"), "second,second")
    }
  }

  test("a flash message set together with regenerating the session (login) is shown next") {
    withStatefulClient { client =>
      client.send("regenerate-and-flash/welcome")
      assertEquals(client.send("flash-get"), "welcome,welcome")
    }
  }

  test("requests that do not read flash keep the message") {
    withStatefulClient { client =>
      client.send("flash-set/saved")
      client.send("session-id")
      client.send("getopt-session-value")
      assertEquals(client.send("flash-get"), "saved,saved")
      assertEquals(client.send("flash-get"), "none,none")
    }
  }

  test("a message read during the request that sets it is deleted with that request") {
    withStatefulClient { client =>
      assertEquals(client.send("flash-set-and-get/now"), "now")
      assertEquals(client.send("flash-get"), "none,none")
    }
  }

  test("regenerate preserves data but issues a new session ID") {
    withStatefulClient { client =>
      client.send("set-session-value/myValue")
      val idBefore = client.send("session-id")
      client.send("regenerate-session")
      val idAfter = client.send("session-id")
      assertNotEquals(idBefore, idAfter)
      val data = client.send("get-session-value")
      assertEquals(data, "myValue")
    }
  }

  test("default session store uses the configured absolute timeout") {
    val config = SessionConfig.default.withSecure(false).withAbsoluteTimeout(Some(Duration.ofSeconds(-1)))
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), config = config)
    withHandler(handler) { base =>
      val client = new StatefulClient(base)
      client.send("set-session-value/value1")
      assertEquals(client.send("getopt-session-value"), "not found")
    }
  }

  test("an explicitly supplied session store keeps its own expiration policy") {
    val config = SessionConfig.default.withSecure(false).withAbsoluteTimeout(Some(Duration.ofSeconds(-1)))
    val store = InMemorySessionStore(SessionConfig.default)
    val handler = SharafHandler.sessions(SharafHandler.routes(routes), store = Some(store), config = config)
    withHandler(handler) { base =>
      val client = new StatefulClient(base)
      client.send("set-session-value/value1")
      assertEquals(client.send("getopt-session-value"), "value1")
    }
  }

  test("concurrent requests each see only their own session") {
    val parallelism = 8
    // every request waits here until all are inside the handler, so their sessions are in use at the same time
    val allInside = new CountDownLatch(parallelism)
    val concurrentRoutes = Routes { case GET -> Path("set-wait-get", value) =>
      Session.current.set("key1", value)
      allInside.countDown()
      val overlapped = allInside.await(10, TimeUnit.SECONDS)
      Response.withBody(s"$overlapped,${Session.current.get[String]("key1")}")
    }
    val handler = SharafHandler.exceptions(
      SharafHandler.sessions(SharafHandler.routes(concurrentRoutes), config = SessionConfig.default.withSecure(false))
    )
    withHandler(handler) { base =>
      val pool = Executors.newFixedThreadPool(parallelism)
      try {
        val results = (1 to parallelism).map { i =>
          pool.submit(() => request.get(uri"$base/set-wait-get/value$i").send(httpBackend))
        }
        results.zipWithIndex.foreach { (result, index) =>
          val response = result.get(20, TimeUnit.SECONDS)
          assertEquals(response.code.code, 200, response.body)
          assertEquals(response.body, s"true,value${index + 1}")
        }
      } finally {
        pool.shutdownNow()
        pool.awaitTermination(5, TimeUnit.SECONDS)
      }
    }
  }

  /** An in-memory store that counts the sessions it creates. */
  private final class CountingStore extends SessionStore {
    private val underlying = InMemorySessionStore(SessionConfig.default)
    @volatile var created = 0
    override def create(): Session =
      created += 1
      underlying.create()
    override def load(sessionId: String): Option[Session] = underlying.load(sessionId)
    override def save(session: Session): Unit = underlying.save(session)
    override def delete(sessionId: String): Unit = underlying.delete(sessionId)
  }
}
