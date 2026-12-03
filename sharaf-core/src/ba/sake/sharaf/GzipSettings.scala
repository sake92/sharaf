package ba.sake.sharaf

import ba.sake.sharaf.handlers.GzipContentEncoder

final class GzipSettings private (
    val level: Int,
    val bufferSize: Int,
    val compressibleMediaTypes: Set[String]
) {

  require(level >= 1 && level <= 9, "Gzip level must be between 1 and 9")
  require(bufferSize > 0, "Gzip buffer size must be positive")
  CompressionSettings.validateMediaTypes(compressibleMediaTypes)

  def withLevel(level: Int): GzipSettings = copy(level = level)

  def withBufferSize(bufferSize: Int): GzipSettings = copy(bufferSize = bufferSize)

  def withCompressibleMediaTypes(mediaTypes: Set[String]): GzipSettings =
    copy(compressibleMediaTypes = mediaTypes)

  /** The same compression as [[CompressionSettings]] with gzip as its only encoder. */
  def toCompressionSettings: CompressionSettings =
    CompressionSettings.default
      .withEncoders(ContentEncoder.gzip(level, bufferSize))
      .withCompressibleMediaTypes(compressibleMediaTypes)

  private def copy(
      level: Int = level,
      bufferSize: Int = bufferSize,
      compressibleMediaTypes: Set[String] = compressibleMediaTypes
  ): GzipSettings =
    new GzipSettings(
      level = level,
      bufferSize = bufferSize,
      compressibleMediaTypes = CompressionSettings.normalizeMediaTypes(compressibleMediaTypes)
    )
}

object GzipSettings {

  /** Standard gzip compression with an 8 KiB output buffer and common compressible media types.
    *
    * Lower levels trade compression ratio for less CPU time per response.
    */
  val default: GzipSettings = new GzipSettings(
    level = GzipContentEncoder.DefaultLevel,
    bufferSize = GzipContentEncoder.DefaultBufferSize,
    compressibleMediaTypes = CompressionSettings.defaultCompressibleMediaTypes
  )
}
