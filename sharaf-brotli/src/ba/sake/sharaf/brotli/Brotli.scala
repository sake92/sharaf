package ba.sake.sharaf.brotli

import java.io.OutputStream

import com.aayushatharva.brotli4j.Brotli4jLoader
import com.aayushatharva.brotli4j.encoder.EncoderJNI

import ba.sake.sharaf.ContentEncoder

/** Brotli (RFC 7932) response compression through brotli4j's native library. */
object Brotli {

  /** Whether brotli4j found a native library for this platform. */
  def isAvailable: Boolean = Brotli4jLoader.isAvailable

  /** Why the native library could not be loaded, when it could not. */
  def unavailabilityCause: Option[Throwable] = Option(Brotli4jLoader.getUnavailabilityCause)

  /** A `br` encoder for [[ba.sake.sharaf.CompressionSettings]].
    *
    * @throws IllegalStateException
    *   when the native library for this platform is not on the classpath. Use [[isAvailable]] to fall back to other
    *   encoders instead.
    */
  def encoder(settings: BrotliSettings = BrotliSettings.default): ContentEncoder = {
    unavailabilityCause.foreach { cause =>
      throw IllegalStateException(
        "The brotli native library is not available. Add the com.aayushatharva.brotli4j:native-<os>-<arch> " +
          "dependency for the platform the application runs on.",
        cause
      )
    }
    BrotliContentEncoder(settings)
  }
}

/** Native encoder state cannot be reset, so each response creates and destroys its own. */
private[brotli] final class BrotliContentEncoder(settings: BrotliSettings) extends ContentEncoder {

  override val name: String = "br"

  override def encode(output: OutputStream)(writeBody: OutputStream => Unit): Unit = {
    val encoder = new EncoderJNI.Wrapper(settings.bufferSize, settings.quality, settings.windowBits, null)
    val brotli = new BrotliEncoderOutputStream(output, encoder)
    try {
      writeBody(brotli)
      brotli.finish()
    } finally {
      brotli.detach()
      encoder.destroy()
    }
  }
}

/** Buffers writes in the encoder's native input buffer and writes compressed output as the encoder produces it. Like
  * gzip in Sharaf core, `flush` does not force out buffered compressed data. After [[detach]] the native buffer may be
  * freed, so the stream rejects writes.
  */
private[brotli] final class BrotliEncoderOutputStream(out: OutputStream, encoder: EncoderJNI.Wrapper)
    extends OutputStream {
  private val input = encoder.getInputBuffer
  private val singleByte = new Array[Byte](1)
  private var scratch: Array[Byte] = null
  private var finished = false
  private var closed = false

  override def write(value: Int): Unit = {
    singleByte(0) = value.toByte
    write(singleByte, 0, 1)
  }

  override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = {
    if offset < 0 || length < 0 || length > bytes.length - offset then throw new IndexOutOfBoundsException()
    ensureWritable()
    var position = offset
    var remaining = length
    while remaining > 0 do {
      if !input.hasRemaining then encode(EncoderJNI.Operation.PROCESS)
      val count = math.min(remaining, input.remaining)
      input.put(bytes, position, count)
      position += count
      remaining -= count
    }
  }

  /** Completes the brotli stream without closing the underlying stream. */
  def finish(): Unit =
    if !finished then {
      ensureOpen()
      encode(EncoderJNI.Operation.FINISH)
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

  /** Stops using the encoder, so its native state can be destroyed. */
  def detach(): Unit = {
    finished = true
    closed = true
  }

  /** Pushes the buffered input with `op`, then writes all output the encoder has. */
  private def encode(op: EncoderJNI.Operation): Unit = {
    var hasInput = true
    var done = false
    while !done do {
      if !encoder.isSuccess then throw new java.io.IOException("Brotli encoding failed")
      else if encoder.hasMoreOutput then writeOutput()
      else if encoder.hasRemainingInput then encoder.push(op, 0)
      else if hasInput then {
        encoder.push(op, input.position)
        hasInput = false
      } else if op == EncoderJNI.Operation.FINISH && !encoder.isFinished then encoder.push(op, 0)
      else done = true
    }
    input.clear()
  }

  private def writeOutput(): Unit = {
    val output = encoder.pull()
    if scratch == null then scratch = new Array[Byte](math.min(input.capacity, 64 * 1024))
    while output.hasRemaining do {
      val count = math.min(output.remaining, scratch.length)
      output.get(scratch, 0, count)
      out.write(scratch, 0, count)
    }
  }

  private def ensureOpen(): Unit =
    if closed then throw new java.io.IOException("Brotli stream closed")

  private def ensureWritable(): Unit = {
    ensureOpen()
    if finished then throw new java.io.IOException("Brotli stream finished")
  }
}
