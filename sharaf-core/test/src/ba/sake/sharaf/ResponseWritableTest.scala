package ba.sake.sharaf

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets.UTF_8

import ba.sake.tupson.{JsonRW, toJson}

class ResponseWritableTest extends munit.FunSuite {

  private case class Payload(message: String, values: Seq[Int]) derives JsonRW

  test("JSON responses stream the same compact UTF-8 as the string renderer") {
    val payload = Payload("č😀\"\\\n", Seq(1, 2, 3))
    val output = new ByteArrayOutputStream()

    ResponseWritable[Payload].write(payload, output)

    val actual = new String(output.toByteArray, UTF_8)
    assertEquals(actual, payload.toJson(spaces = 0, sort = false))
  }

  private case class Item(id: Int, text: String) derives JsonRW

  /** Counts the values read, and remembers whether it was closed. */
  private final class Cursor(size: Int, failAt: Int = -1) extends Iterator[Item] with AutoCloseable {
    var read = 0
    var closed = false
    override def hasNext: Boolean = read < size
    override def next(): Item = {
      if read == failAt then throw new IllegalStateException("cursor failed")
      read += 1
      Item(read, "x" * 1000)
    }
    override def close(): Unit = closed = true
  }

  test("JSON stream values are read while the response is written, and closed at the end") {
    val size = 1000
    val cursor = Cursor(size)
    var readAtFirstWrite = -1
    val output = new ByteArrayOutputStream() {
      override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = {
        if readAtFirstWrite < 0 then readAtFirstWrite = cursor.read
        super.write(bytes, offset, length)
      }
    }
    val body = JsonStreamResponse.lines(cursor)
    assertEquals(cursor.read, 0)

    ResponseWritable[JsonStreamResponse].write(body, output)

    assert(readAtFirstWrite > 0 && readAtFirstWrite < size, s"values read at the first write: $readAtFirstWrite")
    assertEquals(output.toString("UTF-8").linesIterator.size, size)
    assert(cursor.closed)
  }

  test("JSON stream values are closed when reading them fails") {
    val cursor = Cursor(10, failAt = 5)
    intercept[IllegalStateException] {
      ResponseWritable[JsonStreamResponse].write(JsonStreamResponse.array(cursor), new ByteArrayOutputStream())
    }
    assert(cursor.closed)
  }
}
