package ba.sake.sharaf.handlers

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import sttp.client4.quick.*
import sttp.model.StatusCode
import ba.sake.tupson.JsonRW
import ba.sake.sharaf.*

abstract class AbstractResponseBodyTest extends munit.FunSuite with ServerFixture {
  import AbstractResponseBodyTest.Car

  for kind <- Seq("bytes", "inputstream", "geny") do {
    test(s"$kind response writes its bytes and content type") {
      val text = "response bytes čćž"
      val routes = Routes { case GET -> Path() =>
        if kind == "bytes" then Response.withBody(text.getBytes(UTF_8))
        else if kind == "inputstream" then Response.withBody(new ByteArrayInputStream(text.getBytes(UTF_8)))
        else {
          val writable: geny.Writable = text.getBytes(UTF_8)
          Response.withBody(writable)
        }
      }
      withServer(routes, ExceptionMapper.default) { base =>
        val response = request.get(uri"$base/").send(httpBackend)
        assertEquals(response.code, StatusCode.Ok)
        assertEquals(response.body, text)
        assertEquals(response.headers("Content-Type"), Seq("application/octet-stream"))
      }
    }
  }

  for scenario <- Seq(
      (
        name = "array",
        body = (cars: Iterator[Car]) => JsonStreamResponse.array(cars),
        expected = """[{"id":1,"name":"Fiat"},{"id":2,"name":"Škoda"}]""",
        expectedEmpty = "[]",
        contentType = "application/json; charset=utf-8"
      ),
      (
        name = "lines",
        body = (cars: Iterator[Car]) => JsonStreamResponse.lines(cars),
        expected = "{\"id\":1,\"name\":\"Fiat\"}\n{\"id\":2,\"name\":\"Škoda\"}\n",
        expectedEmpty = "",
        contentType = "application/x-ndjson; charset=utf-8"
      )
    )
  do {
    test(s"JSON stream response writes ${scenario.name}") {
      val routes = Routes {
        case GET -> Path("cars")  => Response.withBody(scenario.body(Iterator(Car(1, "Fiat"), Car(2, "Škoda"))))
        case GET -> Path("empty") => Response.withBody(scenario.body(Iterator.empty))
      }
      withServer(routes, ExceptionMapper.default) { base =>
        val response = request.get(uri"$base/cars").send(httpBackend)
        assertEquals(response.code, StatusCode.Ok)
        assertEquals(response.body, scenario.expected)
        assertEquals(response.headers("Content-Type"), Seq(scenario.contentType))
        assertEquals(request.get(uri"$base/empty").send(httpBackend).body, scenario.expectedEmpty)
      }
    }
  }

  test("file response writes its bytes, content type and filename") {
    val directory = Files.createTempDirectory("sharaf-response-")
    val file = directory.resolve("text_file.txt")
    try {
      Files.write(file, "a text file".getBytes(UTF_8))
      val routes = Routes { case GET -> Path() => Response.withBody(file) }
      withServer(routes, ExceptionMapper.default) { base =>
        val response = request.get(uri"$base/").send(httpBackend)
        assertEquals(response.code, StatusCode.Ok)
        assertEquals(response.body, "a text file")
        assertEquals(response.headers("Content-Type"), Seq("application/octet-stream"))
        assertEquals(response.headers("Content-Disposition"), Seq("attachment; filename=\"text_file.txt\""))
      }
    } finally {
      Files.deleteIfExists(file)
      Files.delete(directory)
    }
  }
}

object AbstractResponseBodyTest {
  case class Car(id: Int, name: String) derives JsonRW
}
