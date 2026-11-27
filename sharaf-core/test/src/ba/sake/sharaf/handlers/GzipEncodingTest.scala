package ba.sake.sharaf.handlers

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, IOException, OutputStream}
import java.util.zip.{Deflater, GZIPInputStream}

class GzipEncodingTest extends munit.FunSuite {

  private def compressible(size: Int): Array[Byte] =
    Array.tabulate(size)(i => ("abcdefgh" + (i / 64)).charAt(i % 8).toByte)

  /** Pseudo-random bytes, so deflate output is larger than the buffer and is written in several chunks. */
  private def incompressible(size: Int): Array[Byte] = {
    var state = 0x2545f491L
    Array.fill(size) {
      state = state * 6364136223846793005L + 1442695040888963407L
      (state >>> 56).toByte
    }
  }

  private def gunzip(bytes: Array[Byte]): Array[Byte] = new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes()

  private def encode(pool: GzipEncoderPool)(write: OutputStream => Unit): Array[Byte] = {
    val output = new ByteArrayOutputStream()
    val encoder = pool.borrow()
    val gzip = new GzipEncoderOutputStream(output, encoder)
    write(gzip)
    gzip.finish()
    gzip.detach()
    pool.release(encoder, reusable = true)
    output.toByteArray
  }

  private def assertRoundTrip(pool: GzipEncoderPool, body: Array[Byte])(using munit.Location): Unit = {
    val decoded = gunzip(encode(pool)(_.write(body)))
    assert(decoded.sameElements(body), s"size=${body.length}")
  }

  test("round-trips empty, small and multi-megabyte bodies") {
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 2)
    for size <- Seq(0, 1, 7, 512, 513, 64 * 1024, 3 * 1024 * 1024 + 5) do {
      assertRoundTrip(pool, compressible(size))
      assertRoundTrip(pool, incompressible(size))
    }
  }

  test("round-trips single-byte writes") {
    val pool = new GzipEncoderPool(level = 6, bufferSize = 64, capacity = 1)
    val body = incompressible(5000)
    val decoded = gunzip(encode(pool)(out => body.foreach(b => out.write(b.toInt))))
    assert(decoded.sameElements(body))
  }

  test("reused encoders produce the same output as fresh ones") {
    val body = compressible(20_000)
    val fresh = encode(new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1))(_.write(body))
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1)
    encode(pool)(_.write(incompressible(70_000)))
    encode(pool)(_.write(Array.emptyByteArray))
    assert(encode(pool)(_.write(body)).sameElements(fresh))
  }

  test("writes the gzip header and the CRC-32 and size trailer") {
    val body = "hello".getBytes("UTF-8")
    val bytes = encode(new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1))(_.write(body))
    assertEquals(bytes.take(3).toSeq, Seq(0x1f.toByte, 0x8b.toByte, 8.toByte))
    val crc = new java.util.zip.CRC32
    crc.update(body)
    def intLE(at: Int) = (0 until 4).map(i => (bytes(at + i) & 0xff) << (8 * i)).sum
    assertEquals(intLE(bytes.length - 8), crc.getValue.toInt)
    assertEquals(intLE(bytes.length - 4), body.length)
  }

  test("the pool reuses returned encoders and keeps at most its capacity") {
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1)
    val first = pool.borrow()
    val second = pool.borrow()
    assert(first ne second)
    pool.release(first, reusable = true)
    pool.release(second, reusable = true)
    assert(pool.borrow() eq first)
    assert(pool.borrow() ne second)
  }

  test("encoders from failed responses are not reused") {
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1)
    val failed = pool.borrow()
    val gzip = new GzipEncoderOutputStream(new ByteArrayOutputStream(), failed)
    gzip.write(incompressible(10_000))
    gzip.detach()
    pool.release(failed, reusable = false)
    assert(pool.borrow() ne failed)
  }

  test("closing the stream finishes it and later writes are rejected") {
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1)
    val output = new ByteArrayOutputStream()
    val encoder = pool.borrow()
    val gzip = new GzipEncoderOutputStream(output, encoder)
    gzip.write("closed by the writer".getBytes("UTF-8"))
    gzip.close()
    gzip.finish()
    intercept[IOException](gzip.write(1))
    assertEquals(new String(gunzip(output.toByteArray), "UTF-8"), "closed by the writer")
  }

  test("a detached stream no longer uses the encoder") {
    val pool = new GzipEncoderPool(level = 3, bufferSize = 512, capacity = 1)
    val encoder = pool.borrow()
    val gzip = new GzipEncoderOutputStream(new ByteArrayOutputStream(), encoder)
    gzip.finish()
    gzip.detach()
    intercept[IOException](gzip.write(Array[Byte](1, 2, 3)))
    intercept[IOException](gzip.flush())
  }

  test("raw deflate output matches the JDK level") {
    val body = compressible(10_000)
    val bytes = encode(new GzipEncoderPool(level = 9, bufferSize = 512, capacity = 1))(_.write(body))
    val reference = new Deflater(9, true)
    reference.setInput(body)
    reference.finish()
    val buffer = new Array[Byte](64 * 1024)
    val length = reference.deflate(buffer)
    reference.end()
    assertEquals(bytes.slice(10, bytes.length - 8).toSeq, buffer.take(length).toSeq)
  }
}
