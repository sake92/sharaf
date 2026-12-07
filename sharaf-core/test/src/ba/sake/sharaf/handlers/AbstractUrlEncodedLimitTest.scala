package ba.sake.sharaf.handlers

import java.net.{InetSocketAddress, URI}
import java.nio.charset.StandardCharsets.{ISO_8859_1, UTF_8}
import scala.util.Using
import sttp.client4.quick.*
import sttp.model.StatusCode
import ba.sake.sharaf.*

abstract class AbstractUrlEncodedLimitTest extends munit.FunSuite with ServerFixture {

  /** http4s decodes the query itself, so the adapter does not apply `maxQueryParams`. */
  protected def limitsQueryParams: Boolean = true

  private val routes = Routes {
    case GET -> Path("query") => Response.withBody(Request.current.queryParamsRaw.size.toString)
    case POST -> Path("form") => Response.withBody(Request.current.bodyFormRaw("x").size.toString)
    case POST -> Path("body") => Response.withBody(Request.current.bodyString.length.toString)
    case POST -> Path("multipart") => Response.withBody(Request.current.bodyFormRaw.size.toString)
  }

  private def withLimits(limits: BodyLimits)(check: String => Unit): Unit =
    withHandler(SharafHandler.exceptions(SharafHandler.routes(routes)), limits)(check)

  private def post(base: String, path: String, contentType: String, body: String) =
    request.post(uri"$base/$path").contentType(contentType).body(body).send(httpBackend)

  test("text and JSON bodies use the configured body limit") {
    withLimits(BodyLimits.default.withMaxBodyBytes(16)) { base =>
      assertEquals(post(base, "body", "application/json", "a" * 16).body, "16")
      assertEquals(post(base, "body", "application/json", "a" * 17).code, StatusCode.PayloadTooLarge)
    }
  }

  test("URL-encoded forms use the configured form limit") {
    withLimits(BodyLimits.default.withMaxFormBytes(16)) { base =>
      val form = "application/x-www-form-urlencoded"
      assertEquals(post(base, "form", form, "x=" + "a" * 14).body, "1")
      assertEquals(post(base, "form", form, "x=" + "a" * 15).code, StatusCode.PayloadTooLarge)
    }
  }

  test("URL-encoded forms use the configured param limit") {
    withLimits(BodyLimits.default.withMaxFormParams(3)) { base =>
      val form = "application/x-www-form-urlencoded"
      assertEquals(post(base, "form", form, "x=1&x=2&x=3").body, "3")
      assertEquals(post(base, "form", form, "x=1&x=2&x=3&x=4").code, StatusCode.BadRequest)
    }
  }

  test("query strings use the configured param limit") {
    assume(limitsQueryParams, "the adapter does not decode the query itself")
    withLimits(BodyLimits.default.withMaxQueryParams(3)) { base =>
      assertEquals(request.get(uri"$base/query?a=1&b=2&c=3").send(httpBackend).body, "3")
      assertEquals(request.get(uri"$base/query?a=1&b=2&c=3&d=4").send(httpBackend).code, StatusCode.BadRequest)
    }
  }

  test("multipart files use the configured file limit") {
    withLimits(BodyLimits.default.withMaxFileBytes(10)) { base =>
      def upload(content: String) =
        request.post(uri"$base/multipart").multipartBody(multipart("f", content).fileName("f.txt")).send(httpBackend)
      assertEquals(upload("a" * 10).body, "1")
      assertEquals(upload("a" * 11).code, StatusCode.PayloadTooLarge)
    }
  }

  test("limits can be raised above the server's own default") {
    val nineMb = 9 * 1024 * 1024
    withLimits(BodyLimits.default.withMaxBodyBytes(nineMb)) { base =>
      val body = "a" * (nineMb - 1)
      assertEquals(post(base, "body", "text/plain", body).body, body.length.toString)
    }
  }

  test("URL-encoded forms accept the limit and reject a larger fixed-length body") {
    withServer(routes, ExceptionMapper.default) { base =>
      val atLimit = "x=" + ("a" * (BodyLimits.default.maxFormBytes - 2))
      val accepted = request
        .post(uri"$base/body")
        .contentType("application/x-www-form-urlencoded")
        .body(atLimit)
        .send(httpBackend)
      assertEquals(accepted.code, StatusCode.Ok)
      assertEquals(accepted.body, BodyLimits.default.maxFormBytes.toString)
      val parsed = request
        .post(uri"$base/form")
        .contentType("application/x-www-form-urlencoded")
        .body(atLimit)
        .send(httpBackend)
      assertEquals(parsed.code, StatusCode.Ok)
      assertEquals(parsed.body, "1")
      val rejected = request
        .post(uri"$base/form")
        .contentType("application/x-www-form-urlencoded")
        .body(atLimit + "a")
        .send(httpBackend)
      assertEquals(rejected.code, StatusCode.PayloadTooLarge)
    }
  }

  test("URL-encoded chunked bodies are rejected before the final chunk") {
    withServer(routes, ExceptionMapper.default) { base =>
      val uri = URI.create(base)
      Using.resource(new HttpConnection(new InetSocketAddress(uri.getHost, uri.getPort))) { connection =>
        val output = connection.socket.getOutputStream
        val bytes = ("x=" + ("a" * (BodyLimits.default.maxFormBytes - 1))).getBytes(UTF_8)
        val headers =
          s"POST /form HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/x-www-form-urlencoded\r\nTransfer-Encoding: chunked\r\n\r\n${bytes.length.toHexString}\r\n"
        output.write(headers.getBytes(ISO_8859_1))
        output.write(bytes)
        output.write("\r\n".getBytes(ISO_8859_1))
        output.flush()
        val response = connection.readResponse()
        assertEquals(response.status, 413)
        // Closing with unread request bytes may reset the connection instead of a clean EOF; both mean it closed.
        val remaining =
          try connection.remaining()
          catch case _: java.net.SocketException => ""
        assert(remaining.isEmpty || remaining == "URL-encoded form limit exceeded")
      }
    }
  }
}
