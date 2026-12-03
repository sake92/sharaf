package ba.sake.sharaf.handlers

import java.io.{IOException, OutputStream}
import java.util.concurrent.ArrayBlockingQueue
import java.util.zip.{CRC32, Deflater}

import ba.sake.sharaf.ContentEncoder

/** Gzip with a bounded pool of reusable encoders, shared by the responses of the handlers that use it. */
private[sharaf] final class GzipContentEncoder(level: Int, bufferSize: Int) extends ContentEncoder {
  require(level >= 1 && level <= 9, "Gzip level must be between 1 and 9")
  require(bufferSize > 0, "Gzip buffer size must be positive")

  private val encoders = new GzipEncoderPool(level, bufferSize, GzipEncoderPool.defaultCapacity)

  override val name: String = "gzip"

  override def encode(output: OutputStream)(writeBody: OutputStream => Unit): Unit = {
    val encoder = encoders.borrow()
    var gzip: GzipEncoderOutputStream = null
    var completed = false
    try {
      gzip = new GzipEncoderOutputStream(output, encoder)
      writeBody(gzip)
      gzip.finish()
      completed = true
    } finally {
      if gzip != null then gzip.detach()
      encoders.release(encoder, reusable = completed)
    }
  }
}

private[sharaf] object GzipContentEncoder {
  val DefaultLevel = 6
  val DefaultBufferSize: Int = 8 * 1024
}

/** Reusable gzip state for one response at a time: a raw (no zlib header) Deflater, its output buffer and a checksum.
  * Creating a Deflater allocates and zeroes about 256 KiB of native zlib state, so it is reused across responses.
  */
private[handlers] final class GzipEncoder(level: Int, bufferSize: Int) {
  val deflater = new Deflater(level, true)
  val buffer = new Array[Byte](math.max(bufferSize, GzipEncoder.TrailerBytes))
  val crc = new CRC32
  val singleByte = new Array[Byte](1)

  def reset(): Unit = {
    deflater.reset()
    crc.reset()
  }
}

private[handlers] object GzipEncoder {
  val TrailerBytes = 8
}

/** A bounded pool of encoders, shared by the responses of one GzipHandler.
  *
  * Pooling is per handler rather than per thread: servers that run one virtual thread per connection would otherwise
  * keep native zlib state for every connection. When the pool is empty a new encoder is created; when it is full the
  * returned encoder is released, so memory is bounded by `capacity` idle encoders.
  */
private[handlers] final class GzipEncoderPool(level: Int, bufferSize: Int, capacity: Int) {
  private val idle = new ArrayBlockingQueue[GzipEncoder](capacity)

  def borrow(): GzipEncoder = {
    val encoder = idle.poll()
    if encoder != null then encoder else new GzipEncoder(level, bufferSize)
  }

  /** Returns an encoder that finished its response; others may hold partial state and are released instead. */
  def release(encoder: GzipEncoder, reusable: Boolean): Unit =
    if reusable then {
      encoder.reset()
      if !idle.offer(encoder) then encoder.deflater.end()
    } else encoder.deflater.end()
}

private[handlers] object GzipEncoderPool {
  def defaultCapacity: Int = 2 * Runtime.getRuntime.availableProcessors()
}

/** Gzip (RFC 1952) member written with a borrowed encoder: a fixed header, the deflate stream, then CRC-32 and the
  * input size modulo 2^32 as the trailer. Like `GZIPOutputStream` without sync flush, `flush` does not force out
  * buffered compressed data. After [[detach]], the encoder belongs to the pool and the stream rejects writes.
  */
private[handlers] final class GzipEncoderOutputStream(out: OutputStream, encoder: GzipEncoder) extends OutputStream {
  private val deflater = encoder.deflater
  private val buffer = encoder.buffer
  private var inputBytes = 0L
  private var finished = false
  private var closed = false

  out.write(GzipEncoderOutputStream.Header)

  override def write(value: Int): Unit = {
    encoder.singleByte(0) = value.toByte
    write(encoder.singleByte, 0, 1)
  }

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = {
    if offset < 0 || length < 0 || length > bytes.length - offset then throw new IndexOutOfBoundsException()
    ensureWritable()
    if length > 0 then {
      encoder.crc.update(bytes, offset, length)
      inputBytes += length
      deflater.setInput(bytes, offset, length)
      while !deflater.needsInput() do deflate()
    }
  }

  /** Completes the gzip member without closing the underlying stream. */
  def finish(): Unit =
    if !finished then {
      ensureOpen()
      deflater.finish()
      while !deflater.finished() do deflate()
      writeIntLE(buffer, 0, encoder.crc.getValue.toInt)
      writeIntLE(buffer, 4, inputBytes.toInt)
      out.write(buffer, 0, GzipEncoder.TrailerBytes)
      finished = true
    }

  override def flush(): Unit = {
    ensureOpen()
    out.flush()
  }

  override def close(): Unit =
    if !closed then {
      finish()
      closed = true
      out.close()
    }

  /** Stops using the encoder, so it can go back to the pool. */
  def detach(): Unit = {
    finished = true
    closed = true
  }

  private def deflate(): Unit = {
    val count = deflater.deflate(buffer, 0, buffer.length, Deflater.NO_FLUSH)
    if count > 0 then out.write(buffer, 0, count)
  }

  private def ensureOpen(): Unit =
    if closed then throw new IOException("Gzip stream closed")

  private def ensureWritable(): Unit = {
    ensureOpen()
    if finished then throw new IOException("Gzip stream finished")
  }

  private def writeIntLE(target: Array[Byte], offset: Int, value: Int): Unit = {
    target(offset) = value.toByte
    target(offset + 1) = (value >>> 8).toByte
    target(offset + 2) = (value >>> 16).toByte
    target(offset + 3) = (value >>> 24).toByte
  }
}

private[handlers] object GzipEncoderOutputStream {
  // ID1 ID2, CM = deflate, no flags, no mtime, no extra flags, OS = unknown
  private val Header: Array[Byte] = Array(0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 0xff).map(_.toByte)
}
