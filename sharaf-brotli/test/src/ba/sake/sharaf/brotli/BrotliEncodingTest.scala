package ba.sake.sharaf.brotli

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, IOException, OutputStream}

import scala.util.Using

import com.aayushatharva.brotli4j.decoder.BrotliInputStream

class BrotliEncodingTest extends munit.FunSuite {

  private def compressible(size: Int): Array[Byte] =
    Array.tabulate(size)(i => ("abcdefgh" + (i / 64)).charAt(i % 8).toByte)

  /** Pseudo-random bytes, so compressed output is larger than the buffer and is written in several chunks. */
  private def incompressible(size: Int): Array[Byte] = {
    var state = 0x2545f491L
    Array.fill(size) {
      state = state * 6364136223846793005L + 1442695040888963407L
      (state >>> 56).toByte
    }
  }

  private def unbrotli(bytes: Array[Byte]): Array[Byte] =
    Using.resource(new BrotliInputStream(new ByteArrayInputStream(bytes)))(_.readAllBytes())

  private def encode(settings: BrotliSettings)(write: OutputStream => Unit): Array[Byte] = {
    val output = new ByteArrayOutputStream()
    Brotli.encoder(settings).encode(output)(write)
    output.toByteArray
  }

  test("the native library is available on this platform") {
    assert(Brotli.isAvailable, Brotli.unavailabilityCause.toString)
  }

  test("round-trips empty, small and multi-megabyte bodies") {
    val settings = BrotliSettings.default.withBufferSize(512)
    for size <- Seq(0, 1, 7, 512, 513, 64 * 1024, 3 * 1024 * 1024 + 5) do {
      for body <- Seq(compressible(size), incompressible(size)) do {
        val decoded = unbrotli(encode(settings)(_.write(body)))
        assert(decoded.sameElements(body), s"size=$size")
      }
    }
  }

  test("round-trips single-byte writes at every quality") {
    val body = incompressible(5000) ++ compressible(5000)
    for quality <- 0 to 11 do {
      val settings = BrotliSettings.default.withQuality(quality).withBufferSize(64)
      val decoded = unbrotli(encode(settings)(out => body.foreach(b => out.write(b.toInt))))
      assert(decoded.sameElements(body), s"quality=$quality")
    }
  }

  test("compresses repetitive text") {
    val body = ("""{"id":1,"name":"compressible text","tags":["one","two"]},""" * 500).getBytes("UTF-8")
    val encoded = encode(BrotliSettings.default)(_.write(body))
    assert(encoded.length < body.length / 10, s"${encoded.length} of ${body.length}")
  }

  test("the encoder leaves the response stream open") {
    var closed = false
    val output = new ByteArrayOutputStream() {
      override def close(): Unit = closed = true
    }
    Brotli.encoder().encode(output)(_.write("open".getBytes("UTF-8")))
    assert(!closed)
    assertEquals(new String(unbrotli(output.toByteArray), "UTF-8"), "open")
  }

  test("closing the stream finishes it and later writes are rejected") {
    val output = new ByteArrayOutputStream()
    var escaped: OutputStream = null
    Brotli.encoder().encode(output) { brotli =>
      escaped = brotli
      brotli.write("closed by the writer".getBytes("UTF-8"))
      brotli.close()
      intercept[IOException](brotli.write(1))
    }
    assertEquals(new String(unbrotli(output.toByteArray), "UTF-8"), "closed by the writer")
    // The native state is gone once encode returns.
    intercept[IOException](escaped.write(Array[Byte](1, 2, 3)))
    intercept[IOException](escaped.flush())
  }

  test("a failing body writer propagates its exception") {
    val failure = intercept[IllegalStateException] {
      Brotli.encoder().encode(new ByteArrayOutputStream()) { brotli =>
        brotli.write(incompressible(100_000))
        throw IllegalStateException("writer failed")
      }
    }
    assertEquals(failure.getMessage, "writer failed")
  }

  test("settings are validated") {
    intercept[IllegalArgumentException](BrotliSettings.default.withQuality(12))
    intercept[IllegalArgumentException](BrotliSettings.default.withQuality(-1))
    intercept[IllegalArgumentException](BrotliSettings.default.withWindowBits(9))
    intercept[IllegalArgumentException](BrotliSettings.default.withWindowBits(25))
    intercept[IllegalArgumentException](BrotliSettings.default.withBufferSize(0))
  }
}
