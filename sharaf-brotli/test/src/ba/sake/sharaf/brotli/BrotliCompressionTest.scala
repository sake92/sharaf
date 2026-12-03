package ba.sake.sharaf.brotli

import java.io.ByteArrayInputStream
import java.net.{InetSocketAddress, URI}
import java.nio.charset.StandardCharsets.UTF_8
import java.util.zip.GZIPInputStream

import scala.util.Using

import com.aayushatharva.brotli4j.decoder.BrotliInputStream

import ba.sake.sharaf.*
import ba.sake.sharaf.handlers.HttpConnection
import ba.sake.sharaf.undertow.UndertowSharafServer

class BrotliCompressionTest extends munit.FunSuite {

  private val text = "brotli and gzip both compress this repetitive text. " * 200

  private val settings = CompressionSettings.default.withEncoders(Brotli.encoder(), ContentEncoder.gzip())

  private val handler = SharafHandler.compression(
    SharafHandler.routes(Routes {
      case GET -> Path("text") => Response.withBody(text)
      case GET -> Path("etag") => Response.withBody(text).settingHeader("ETag", "\"v1\"")
    }),
    settings
  )

  private def withConnection(check: HttpConnection => Unit): Unit = {
    val server = UndertowSharafServer(handler, "127.0.0.1", 0, None)
    server.start()
    try Using.resource(new HttpConnection(new InetSocketAddress("127.0.0.1", server.port)))(check)
    finally server.stop()
  }

  private def unbrotli(bytes: Array[Byte]): String =
    new String(Using.resource(new BrotliInputStream(new ByteArrayInputStream(bytes)))(_.readAllBytes()), UTF_8)

  private def gunzip(bytes: Array[Byte]): String =
    new String(Using.resource(new GZIPInputStream(new ByteArrayInputStream(bytes)))(_.readAllBytes()), UTF_8)

  test("brotli is preferred when the client accepts both") {
    withConnection { connection =>
      val response = connection.request("GET", "/text", headers = Seq("Accept-Encoding" -> "gzip, deflate, br"))
      assertEquals(response.status, 200)
      assertEquals(response.headers.get("content-encoding"), Some("br"))
      assert(response.headers("vary").split(",").map(_.trim.toLowerCase).contains("accept-encoding"))
      assert(response.bodyBytes.length < text.length / 10)
      assertEquals(unbrotli(response.bodyBytes), text)
    }
  }

  test("gzip serves clients that do not accept brotli or prefer gzip") {
    withConnection { connection =>
      for acceptEncoding <- Seq("gzip", "br;q=0.5, gzip") do {
        val response = connection.request("GET", "/text", headers = Seq("Accept-Encoding" -> acceptEncoding))
        assertEquals(response.headers.get("content-encoding"), Some("gzip"), acceptEncoding)
        assertEquals(gunzip(response.bodyBytes), text)
      }
    }
  }

  test("identity serves clients that accept neither") {
    withConnection { connection =>
      val response = connection.request("GET", "/text", headers = Seq("Accept-Encoding" -> "identity"))
      assertEquals(response.headers.get("content-encoding"), None)
      assertEquals(response.body, text)
    }
  }

  test("brotli bodies get a weak ETag") {
    withConnection { connection =>
      val response = connection.request("GET", "/etag", headers = Seq("Accept-Encoding" -> "br"))
      assertEquals(response.headers.get("content-encoding"), Some("br"))
      assertEquals(response.headers.get("etag"), Some("W/\"v1\""))
      assertEquals(unbrotli(response.bodyBytes), text)
    }
  }
}
