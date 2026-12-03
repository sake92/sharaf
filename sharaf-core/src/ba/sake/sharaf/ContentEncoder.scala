package ba.sake.sharaf

import java.io.OutputStream

import ba.sake.sharaf.handlers.GzipContentEncoder

/** A content coding (RFC 9110, section 8.4.1) that [[SharafHandler.compression]] can apply to response bodies.
  *
  * One encoder serves all responses of a handler, possibly concurrently, so implementations must be thread-safe.
  */
trait ContentEncoder {

  /** The content-coding token sent in `Content-Encoding` and matched against `Accept-Encoding`, such as `gzip` or
    * `br`. Matching ignores case.
    */
  def name: String

  /** Writes the body that `writeBody` produces, encoded, to `output`.
    *
    * The encoding is complete when this returns. `output` belongs to the server adapter: implementations leave it open
    * unless `writeBody` closes the stream it was given.
    */
  def encode(output: OutputStream)(writeBody: OutputStream => Unit): Unit
}

object ContentEncoder {

  /** Gzip (RFC 1952) at `level` (1 to 9), writing compressed output in chunks of up to `bufferSize` bytes.
    *
    * Lower levels trade compression ratio for less CPU time per response.
    */
  def gzip(
      level: Int = GzipContentEncoder.DefaultLevel,
      bufferSize: Int = GzipContentEncoder.DefaultBufferSize
  ): ContentEncoder =
    GzipContentEncoder(level, bufferSize)
}
