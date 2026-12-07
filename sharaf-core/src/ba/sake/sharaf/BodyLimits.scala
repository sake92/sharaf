package ba.sake.sharaf

/** Limits for reading requests. A body over its size limit is rejected with `413 Payload Too Large` before it is read
  * in full; a query string or URL-encoded form with too many params is rejected with `400 Bad Request`. Pass them to
  * the server, e.g. `UndertowSharafServer(..., bodyLimits = ...)`.
  *
  * @param maxBodyBytes
  *   text and JSON bodies (`bodyString`, `bodyJson`); `bodyInputStream` is not limited
  * @param maxFormBytes
  *   URL-encoded forms
  * @param maxMultipartBytes
  *   whole multipart forms, files included
  * @param maxFileBytes
  *   each file in a multipart form
  * @param maxQueryParams
  *   params in the query string, repeated names included. Each costs a map update, so this bounds the work an
  *   untrusted query can cause. The http4s adapter takes the params http4s already decoded and does not apply it.
  * @param maxFormParams
  *   params in a URL-encoded form, repeated names included
  */
final class BodyLimits private (
    val maxBodyBytes: Int,
    val maxFormBytes: Int,
    val maxMultipartBytes: Long,
    val maxFileBytes: Long,
    val maxQueryParams: Int,
    val maxFormParams: Int
) {
  require(maxBodyBytes >= 0, s"maxBodyBytes must not be negative (was $maxBodyBytes)")
  require(maxFormBytes >= 0, s"maxFormBytes must not be negative (was $maxFormBytes)")
  require(maxMultipartBytes >= 0, s"maxMultipartBytes must not be negative (was $maxMultipartBytes)")
  require(maxFileBytes >= 0, s"maxFileBytes must not be negative (was $maxFileBytes)")
  require(maxQueryParams >= 0, s"maxQueryParams must not be negative (was $maxQueryParams)")
  require(maxFormParams >= 0, s"maxFormParams must not be negative (was $maxFormParams)")

  def withMaxBodyBytes(value: Int): BodyLimits = copy(maxBodyBytes = value)

  def withMaxFormBytes(value: Int): BodyLimits = copy(maxFormBytes = value)

  def withMaxMultipartBytes(value: Long): BodyLimits = copy(maxMultipartBytes = value)

  def withMaxFileBytes(value: Long): BodyLimits = copy(maxFileBytes = value)

  def withMaxQueryParams(value: Int): BodyLimits = copy(maxQueryParams = value)

  def withMaxFormParams(value: Int): BodyLimits = copy(maxFormParams = value)

  /** The largest body any reader accepts. */
  private[sharaf] def largest: Long =
    maxMultipartBytes.max(maxBodyBytes.toLong).max(maxFormBytes.toLong)

  private def copy(
      maxBodyBytes: Int = maxBodyBytes,
      maxFormBytes: Int = maxFormBytes,
      maxMultipartBytes: Long = maxMultipartBytes,
      maxFileBytes: Long = maxFileBytes,
      maxQueryParams: Int = maxQueryParams,
      maxFormParams: Int = maxFormParams
  ) = new BodyLimits(maxBodyBytes, maxFormBytes, maxMultipartBytes, maxFileBytes, maxQueryParams, maxFormParams)

  override def toString: String =
    s"BodyLimits(maxBodyBytes=$maxBodyBytes, maxFormBytes=$maxFormBytes, maxMultipartBytes=$maxMultipartBytes, " +
      s"maxFileBytes=$maxFileBytes, maxQueryParams=$maxQueryParams, maxFormParams=$maxFormParams)"
}

object BodyLimits {
  val default: BodyLimits = new BodyLimits(
    maxBodyBytes = 8 * 1024 * 1024,
    maxFormBytes = 1024 * 1024,
    maxMultipartBytes = 32L * 1024 * 1024,
    maxFileBytes = 16L * 1024 * 1024,
    maxQueryParams = 1000,
    maxFormParams = 1000
  )
}
