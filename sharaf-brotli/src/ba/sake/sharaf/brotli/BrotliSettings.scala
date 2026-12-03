package ba.sake.sharaf.brotli

/** Brotli encoder settings.
  *
  * @param quality
  *   0 (fastest) to 11 (smallest output). Quality 11 is far slower than gzip and suits precompressed static files
  *   rather than per-response compression.
  * @param windowBits
  *   base-2 logarithm of the sliding window size, 10 to 24. Larger windows find more distant repetitions and need more
  *   memory per response.
  * @param bufferSize
  *   bytes of body passed to the native encoder at a time, and the largest chunk written to the response.
  */
final class BrotliSettings private (
    val quality: Int,
    val windowBits: Int,
    val bufferSize: Int
) {

  require(quality >= 0 && quality <= 11, "Brotli quality must be between 0 and 11")
  require(windowBits >= 10 && windowBits <= 24, "Brotli window bits must be between 10 and 24")
  require(bufferSize > 0, "Brotli buffer size must be positive")

  def withQuality(quality: Int): BrotliSettings = copy(quality = quality)

  def withWindowBits(windowBits: Int): BrotliSettings = copy(windowBits = windowBits)

  def withBufferSize(bufferSize: Int): BrotliSettings = copy(bufferSize = bufferSize)

  private def copy(
      quality: Int = quality,
      windowBits: Int = windowBits,
      bufferSize: Int = bufferSize
  ): BrotliSettings =
    new BrotliSettings(quality = quality, windowBits = windowBits, bufferSize = bufferSize)
}

object BrotliSettings {

  /** Quality 4 with brotli's default 4 MiB window and a 16 KiB buffer.
    *
    * Quality 4 compresses at about the speed of gzip level 6, with smaller output.
    */
  val default: BrotliSettings = new BrotliSettings(quality = 4, windowBits = 22, bufferSize = 16 * 1024)
}
