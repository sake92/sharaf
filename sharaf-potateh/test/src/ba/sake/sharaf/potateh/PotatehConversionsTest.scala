package ba.sake.sharaf.potateh

import sttp.model.StatusCode
import ba.sake.potateh.ResponseBody
import ba.sake.sharaf.*

class PotatehConversionsTest extends munit.FunSuite {

  private def fields(response: Response[?], method: String = "GET"): Seq[(String, String)] =
    PotatehConversions.toResponse(response, method).headers.fields.map(f => f.name -> f.value)

  private def bodyLength(response: Response[?], method: String = "GET"): Option[Long] =
    PotatehConversions.toResponse(response, method).body match {
      case writer: ResponseBody.Writer => writer.length
      case ResponseBody.Empty          => Some(0L)
      case other                       => fail(s"unexpected body $other")
    }

  private def rejects(response: => Response[?], message: String)(using munit.Location): Unit = {
    val error = intercept[IllegalArgumentException](PotatehConversions.toResponse(response, "GET"))
    assert(error.getMessage.contains(message), error.getMessage)
  }

  test("forwards ordinary headers with every value and renders cookies") {
    val response = Response
      .withBody("ok")
      .settingHeader("X-Multi", Seq("a", "b"))
      .settingHeader("Cache-Control", "no-cache")
      .settingCookie(Cookie("session", "abc"))
    val result = fields(response)
    assert(result.contains("X-Multi" -> "a") && result.contains("X-Multi" -> "b"), result.toString)
    assert(result.contains("Cache-Control" -> "no-cache"), result.toString)
    assert(result.exists((name, value) => name == "Set-Cookie" && value.startsWith("session=abc")), result.toString)
    assert(result.exists(_._1.equalsIgnoreCase("Content-Type")), result.toString)
  }

  test("drops framing and connection headers, in any letter case") {
    val response = Response
      .withBody("ok")
      .settingHeader("content-length", "2")
      .settingHeader("KEEP-ALIVE", "timeout=1")
      .settingHeader("Connection", "keep-alive")
      .settingHeader("X-Kept", "yes")
    val names = fields(response).map(_._1.toLowerCase)
    assert(!names.exists(Set("content-length", "keep-alive", "connection", "transfer-encoding")), names.toString)
    assert(names.contains("x-kept"))
    assertEquals(bodyLength(response), Some(2L))
  }

  test("drops headers named by Connection, wherever Connection appears") {
    val before = Response.withBody("ok").settingHeader("Connection", "X-Hop, x-other").settingHeader("X-Hop", "1")
    val after = Response.withBody("ok").settingHeader("X-Hop", "1").settingHeader("Connection", "X-Hop")
    for response <- Seq(before, after) do {
      val names = fields(response).map(_._1)
      assert(!names.exists(_.equalsIgnoreCase("X-Hop")), names.toString)
      assert(!names.exists(_.equalsIgnoreCase("Connection")), names.toString)
    }
  }

  test("keeps cookies even when Connection names Set-Cookie") {
    val response = Response.withBody("ok").settingHeader("Connection", "Set-Cookie").settingCookie(Cookie("a", "b"))
    assert(fields(response).exists(_._1 == "Set-Cookie"))
  }

  test("426 responses keep Upgrade, even when Connection names it") {
    val response = Response
      .withBody("upgrade required")
      .withStatus(StatusCode.UpgradeRequired)
      .settingHeader("Upgrade", "h2c")
      .settingHeader("Connection", "Upgrade")
    assert(fields(response).contains("Upgrade" -> "h2c"))
  }

  test("rejects connection features Potateh cannot honor") {
    rejects(Response.withBody("x").settingHeader("Connection", "keep-alive, Close"), "response-requested close")
    rejects(Response.withBody("x").settingHeader("Upgrade", "websocket"), "protocol upgrades")
    rejects(Response.withBody("x").settingHeader("Trailer", "X-Checksum"), "response trailers")
  }

  test("validates Content-Length against the body and Transfer-Encoding") {
    rejects(Response.withBody("abc").settingHeader("Content-Length", "x3"), "Invalid response Content-Length")
    rejects(Response.withBody("abc").settingHeader("Content-Length", Seq("3", "3")), "Invalid response Content-Length")
    rejects(Response.withBody("abc").settingHeader("Content-Length", ""), "Invalid response Content-Length")
    rejects(Response.withBody("abc").settingHeader("Content-Length", "99999999999999999999"), "overflow")
    rejects(Response.withBody("abc").settingHeader("Content-Length", "4"), "does not match body length")
    rejects(
      Response.withBody("abc").settingHeader("Content-Length", "3").settingHeader("Transfer-Encoding", "chunked"),
      "Conflicting response framing"
    )
    rejects(Response.withStatus(StatusCode.Ok).settingHeader("Content-Length", "5"), "Nonzero Content-Length")
  }

  test("derives the body length from Content-Length, Transfer-Encoding or the body") {
    assertEquals(bodyLength(Response.withBody("abc")), Some(3L))
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Transfer-Encoding", "chunked")), None)
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Content-Length", "3")), Some(3L))
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Content-Length", "10"), method = "HEAD"), Some(10L))
    assertEquals(
      bodyLength(Response.withStatus(StatusCode.NotModified).settingHeader("Content-Length", "10")),
      Some(10L)
    )
  }

  test("removed headers are not forwarded") {
    val response = Response.withBody("ok").settingHeader("X-Gone", "1").removingHeader("X-Gone")
    assert(!fields(response).exists(_._1.equalsIgnoreCase("X-Gone")))
  }
}
