package ba.sake.sharaf.handlers

import java.io.{ByteArrayOutputStream, OutputStream}
import java.nio.charset.StandardCharsets.UTF_8

import ba.sake.querson.QueryStringMap
import ba.sake.sharaf.*
import ba.sake.sharaf.routing.Path

class CompressionHandlerTest extends munit.FunSuite {

  /** Writes its name before the identity body, so tests can see which encoder ran. */
  private final class MarkerEncoder(override val name: String) extends ContentEncoder {
    override def encode(output: OutputStream)(writeBody: OutputStream => Unit): Unit = {
      output.write(s"[$name]".getBytes(UTF_8))
      writeBody(output)
    }
  }

  private final class TestRequest(acceptEncoding: Seq[String]) extends Request {
    def headers: Map[HttpString, Seq[String]] =
      if acceptEncoding.isEmpty then Map.empty else Map(HttpString("Accept-Encoding") -> acceptEncoding)
    def rawPath: String = "/"
    def queryParamsRaw: QueryStringMap = Map.empty
  }

  private val settings = CompressionSettings.default.withEncoders(MarkerEncoder("br"), MarkerEncoder("gzip"))

  private val app: SharafHandler = _ => Response.withBody("body").settingHeader("Content-Type", "text/plain")

  /** The Content-Encoding and the written body for a request with these Accept-Encoding values. */
  private def respond(acceptEncoding: String*): (encoding: Option[String], body: String) = {
    val response = CompressionHandler(settings, app).handle(
      RequestContext((method = HttpMethod.GET, path = Path("x")), TestRequest(acceptEncoding))
    )
    val output = new ByteArrayOutputStream()
    response.body.foreach(value => response.rw.write(value, output))
    val encoding = response.headerUpdates.effective(HttpString("Content-Encoding"), Seq.empty).flatMap(_.headOption)
    (encoding = encoding, body = output.toString(UTF_8))
  }

  test("ties go to the first configured encoder") {
    assertEquals(respond("gzip, br"), (encoding = Some("br"), body = "[br]body"))
    assertEquals(respond("gzip;q=0.5, br;q=0.5").encoding, Some("br"))
  }

  test("the highest quality wins over server preference") {
    assertEquals(respond("br;q=0.4, gzip;q=0.8"), (encoding = Some("gzip"), body = "[gzip]body"))
    assertEquals(respond("br;q=0.4", "gzip;q=0.8").encoding, Some("gzip"))
  }

  test("codings are matched case-insensitively") {
    assertEquals(respond("GZIP").encoding, Some("gzip"))
  }

  test("q=0 and unnamed codings are not acceptable") {
    assertEquals(respond("br;q=0, gzip").encoding, Some("gzip"))
    assertEquals(respond("gzip").encoding, Some("gzip"))
    assertEquals(respond("br;q=0, gzip;q=0"), (encoding = None, body = "body"))
    assertEquals(respond("deflate, identity").encoding, None)
  }

  test("the wildcard covers codings the request does not name") {
    assertEquals(respond("*").encoding, Some("br"))
    assertEquals(respond("br;q=0, *").encoding, Some("gzip"))
    assertEquals(respond("gzip;q=0.2, *;q=0.5").encoding, Some("br"))
    assertEquals(respond("*;q=0").encoding, None)
  }

  test("requests without Accept-Encoding get the identity body") {
    assertEquals(respond(), (encoding = None, body = "body"))
  }

  test("encoder names must be valid, distinct codings") {
    intercept[IllegalArgumentException](CompressionSettings.default.withEncoders())
    intercept[IllegalArgumentException](CompressionSettings.default.withEncoders(MarkerEncoder("identity")))
    intercept[IllegalArgumentException](CompressionSettings.default.withEncoders(MarkerEncoder("*")))
    intercept[IllegalArgumentException](CompressionSettings.default.withEncoders(MarkerEncoder("x y")))
    intercept[IllegalArgumentException](
      CompressionSettings.default.withEncoders(MarkerEncoder("gzip"), MarkerEncoder("GZIP"))
    )
  }

  test("GzipSettings converts to gzip-only compression with the same media types") {
    val converted = GzipSettings.default.withCompressibleMediaTypes(Set("Text/Plain")).toCompressionSettings
    assertEquals(converted.encoders.map(_.name), Seq("gzip"))
    assertEquals(converted.compressibleMediaTypes, Set("text/plain"))
  }
}
