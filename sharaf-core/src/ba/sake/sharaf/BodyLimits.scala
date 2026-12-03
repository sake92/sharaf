package ba.sake.sharaf

/** Size limits for reading request bodies. A body over its limit is rejected with `413 Payload Too Large` before it is
  * read in full. Pass them to the server, e.g. `UndertowSharafServer(..., bodyLimits = ...)`.
  *
  * @param maxBodyBytes
  *   text and JSON bodies (`bodyString`, `bodyJson`); `bodyInputStream` is not limited
  * @param maxFormBytes
  *   URL-encoded forms
  * @param maxMultipartBytes
  *   whole multipart forms, files included
  * @param maxFileBytes
  *   each file in a multipart form
  */
final class BodyLimits private (
    val maxBodyBytes: Int,
    val maxFormBytes: Int,
    val maxMultipartBytes: Long,
    val maxFileBytes: Long
) {
  require(maxBodyBytes >= 0, s"maxBodyBytes must not be negative (was $maxBodyBytes)")
  require(maxFormBytes >= 0, s"maxFormBytes must not be negative (was $maxFormBytes)")
  require(maxMultipartBytes >= 0, s"maxMultipartBytes must not be negative (was $maxMultipartBytes)")
  require(maxFileBytes >= 0, s"maxFileBytes must not be negative (was $maxFileBytes)")

  def withMaxBodyBytes(value: Int): BodyLimits = copy(maxBodyBytes = value)

  def withMaxFormBytes(value: Int): BodyLimits = copy(maxFormBytes = value)

  def withMaxMultipartBytes(value: Long): BodyLimits = copy(maxMultipartBytes = value)

  def withMaxFileBytes(value: Long): BodyLimits = copy(maxFileBytes = value)

  /** The largest body any reader accepts. */
  private[sharaf] def largest: Long =
    maxMultipartBytes.max(maxBodyBytes.toLong).max(maxFormBytes.toLong)

  private def copy(
      maxBodyBytes: Int = maxBodyBytes,
      maxFormBytes: Int = maxFormBytes,
      maxMultipartBytes: Long = maxMultipartBytes,
      maxFileBytes: Long = maxFileBytes
  ) = new BodyLimits(maxBodyBytes, maxFormBytes, maxMultipartBytes, maxFileBytes)

  override def toString: String =
    s"BodyLimits(maxBodyBytes=$maxBodyBytes, maxFormBytes=$maxFormBytes, maxMultipartBytes=$maxMultipartBytes, maxFileBytes=$maxFileBytes)"
}

object BodyLimits {
  val default: BodyLimits = new BodyLimits(
    maxBodyBytes = 8 * 1024 * 1024,
    maxFormBytes = 1024 * 1024,
    maxMultipartBytes = 32L * 1024 * 1024,
    maxFileBytes = 16L * 1024 * 1024
  )
}
