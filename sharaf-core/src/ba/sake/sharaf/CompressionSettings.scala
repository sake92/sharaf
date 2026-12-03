package ba.sake.sharaf

import java.util.Locale

/** Settings for [[SharafHandler.compression]].
  *
  * `encoders` are in server preference order: when the client accepts several of them with the same quality, the first
  * one is used.
  */
final class CompressionSettings private (
    val encoders: Seq[ContentEncoder],
    val compressibleMediaTypes: Set[String]
) {

  require(encoders.nonEmpty, "At least one content encoder is required")
  require(
    encoders.forall(encoder => CompressionSettings.isValidCodingName(encoder.name)),
    "Content encoder names must be HTTP tokens other than identity and *"
  )
  require(
    encoders.map(_.name.toLowerCase(Locale.ROOT)).distinct.size == encoders.size,
    "Content encoder names must be unique"
  )
  CompressionSettings.validateMediaTypes(compressibleMediaTypes)

  def withEncoders(encoders: ContentEncoder*): CompressionSettings = copy(encoders = encoders.toVector)

  def withCompressibleMediaTypes(mediaTypes: Set[String]): CompressionSettings =
    copy(compressibleMediaTypes = mediaTypes)

  private[sharaf] def isCompressibleMediaType(contentType: String): Boolean = {
    val mediaType = contentType.takeWhile(_ != ';').trim.toLowerCase(Locale.ROOT)
    mediaType != "text/event-stream" && compressibleMediaTypes.contains(mediaType)
  }

  private def copy(
      encoders: Seq[ContentEncoder] = encoders,
      compressibleMediaTypes: Set[String] = compressibleMediaTypes
  ): CompressionSettings =
    new CompressionSettings(
      encoders = encoders,
      compressibleMediaTypes = CompressionSettings.normalizeMediaTypes(compressibleMediaTypes)
    )
}

object CompressionSettings {

  /** Text, JSON, XML, JavaScript and SVG media types. */
  val defaultCompressibleMediaTypes: Set[String] = Set(
    "text/html",
    "text/plain",
    "text/css",
    "text/csv",
    "text/xml",
    "text/javascript",
    "application/json",
    "application/xml",
    "application/javascript",
    "application/x-javascript",
    "application/rtf",
    "image/svg+xml"
  )

  /** Default gzip for the default compressible media types. */
  val default: CompressionSettings = new CompressionSettings(
    encoders = Vector(ContentEncoder.gzip()),
    compressibleMediaTypes = defaultCompressibleMediaTypes
  )

  private[sharaf] def normalizeMediaTypes(mediaTypes: Set[String]): Set[String] =
    mediaTypes.map(_.trim.toLowerCase(Locale.ROOT))

  private[sharaf] def validateMediaTypes(mediaTypes: Set[String]): Unit = {
    require(mediaTypes.nonEmpty, "At least one compressible media type is required")
    require(mediaTypes.forall(isValidMediaType), "Compressible media types must contain a type and subtype")
  }

  private def isValidMediaType(value: String): Boolean = {
    val normalized = value.trim.toLowerCase(Locale.ROOT)
    val slash = normalized.indexOf('/')
    slash > 0 &&
    slash < normalized.length - 1 &&
    normalized.indexOf('/', slash + 1) < 0
  }

  // RFC 9110 token characters
  private val tokenSymbols = "!#$%&'*+-.^_`|~"

  private def isValidCodingName(name: String): Boolean =
    name != null &&
      name.nonEmpty &&
      name != "*" &&
      !name.equalsIgnoreCase("identity") &&
      name.forall(c => (c < 128 && c.isLetterOrDigit) || tokenSymbols.indexOf(c) >= 0)
}
