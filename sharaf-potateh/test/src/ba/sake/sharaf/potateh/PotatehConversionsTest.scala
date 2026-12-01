package ba.sake.sharaf.potateh

import java.io.OutputStream
import java.nio.charset.StandardCharsets.UTF_8
import sttp.model.StatusCode
import ba.sake.potateh.{PotatehBodyAccess, ResponseBody}
import ba.sake.sharaf.*

class PotatehConversionsTest extends munit.FunSuite {

  private def fields(response: Response[?], method: String = "GET"): Seq[(String, String)] =
    PotatehConversions.toResponse(response, method).headers.fields.map(f => f.name -> f.value)

  private def bodyLength(response: Response[?], method: String = "GET"): Long =
    PotatehBodyAccess.length(PotatehConversions.toResponse(response, method).body)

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
    assertEquals(bodyLength(response), 2L)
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

  test("forwards every field in order, also beyond 32 fields and after Connection filtering") {
    val many = (1 to 40).foldLeft(Response.withBody("ok"))((res, i) => res.settingHeader(s"X-H$i", Seq(s"$i", s"$i-b")))
    val forwarded = fields(many).filter(_._1.startsWith("X-H"))
    assertEquals(forwarded.size, 80)
    assertEquals(forwarded.map(_._1).distinct.sortBy(_.drop(3).toInt), (1 to 40).map(i => s"X-H$i"))
    assert(forwarded.containsSlice(Seq("X-H7" -> "7", "X-H7" -> "7-b")), forwarded.toString)

    val filtered = Response
      .withBody("ok")
      .settingHeader("X-A", "1")
      .settingHeader("X-Hop", "2")
      .settingHeader("X-B", Seq("3", "4"))
      .settingHeader("Connection", "X-Hop")
      .settingCookie(Cookie("c", "v"))
    val result = fields(filtered).filter((name, _) => Set("X-A", "X-Hop", "X-B", "Set-Cookie")(name))
    assertEquals(result.filter(_._1 != "Set-Cookie").map(_._2).sorted, Seq("1", "3", "4"))
    assert(result.containsSlice(Seq("X-B" -> "3", "X-B" -> "4")), result.toString)
    assertEquals(result.last._1, "Set-Cookie")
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
    assertEquals(bodyLength(Response.withBody("abc")), 3L)
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Transfer-Encoding", "chunked")), PotatehBodyAccess.UnknownLength)
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Content-Length", "3")), 3L)
    assertEquals(bodyLength(Response.withBody("abc").settingHeader("Content-Length", "10"), method = "HEAD"), 10L)
    assertEquals(
      bodyLength(Response.withStatus(StatusCode.NotModified).settingHeader("Content-Length", "10")),
      10L
    )
  }

  test("built-in String and byte-array bodies have their encoded length") {
    val highSurrogate = "a" + 0xd800.toChar + "b"
    val lowSurrogate = "a" + 0xdc00.toChar + "b"
    Seq("", "ok", "café", "€", "😀", highSurrogate, lowSurrogate).foreach { text =>
      assertEquals(bodyLength(Response.withBody(text)), text.getBytes(UTF_8).length.toLong, text)
    }
    assertEquals(bodyLength(Response.withBody(Array[Byte](1, 2, 3))), 3L)
    rejects(Response.withBody("ć").settingHeader("Content-Length", "1"), "does not match body length")
  }

  private def writtenArray(response: Response[?]): Array[Byte] = {
    var written: Array[Byte] = null
    val output = new OutputStream {
      override def write(b: Int): Unit = fail("expected one array write")
      override def write(b: Array[Byte], off: Int, len: Int): Unit = {
        assert(written == null && off == 0 && len == b.length, "expected one whole-array write")
        written = b
      }
    }
    PotatehConversions.toResponse(response, "GET").body match {
      case writer: ResponseBody.Writer => writer.write(output)
      case other                      => fail(s"expected a writer, got $other")
    }
    written
  }

  test("String and byte-array bodies are passed to Potateh as one uncopied array") {
    def bodyArray(response: Response[?]): Array[Byte] =
      PotatehConversions.toResponse(response, "GET").body match {
        case bytes: ResponseBody.Bytes => PotatehBodyAccess.bytes(bytes)
        case other                     => fail(s"expected a bytes body, got $other")
      }
    assertEquals(new String(bodyArray(Response.withBody("čćž")), UTF_8), "čćž")
    val bytes = Array[Byte](1, 2, 3)
    assert(bodyArray(Response.withBody(bytes)) eq bytes, "byte-array bodies are not copied")
    assert(bodyArray(Response.withBody(bytes).settingHeader("Content-Length", "3")) eq bytes)
  }

  test("an encoded body with Transfer-Encoding stays a writer of unknown length") {
    val bytes = Array[Byte](1, 2, 3)
    val response = Response.withBody(bytes).settingHeader("Transfer-Encoding", "chunked")
    assertEquals(bodyLength(response), PotatehBodyAccess.UnknownLength)
    assert(writtenArray(response) eq bytes, "the writer writes the encoded array as it is")
  }

  test("a custom String serializer keeps the deferred writer with an unknown length") {
    given ResponseWritable[String] with {
      override def write(value: String, outputStream: OutputStream): Unit =
        outputStream.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_16))
      override def headers(value: String): Seq[(HttpString, Seq[String])] = Nil
    }
    assertEquals(bodyLength(Response.withBody("ok")), PotatehBodyAccess.UnknownLength)
  }

  test("removed headers are not forwarded") {
    val response = Response.withBody("ok").settingHeader("X-Gone", "1").removingHeader("X-Gone")
    assert(!fields(response).exists(_._1.equalsIgnoreCase("X-Gone")))
  }
}
