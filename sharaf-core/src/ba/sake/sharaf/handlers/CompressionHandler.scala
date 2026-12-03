package ba.sake.sharaf.handlers

import java.io.OutputStream
import java.util.Locale

import sttp.model.HeaderNames

import ba.sake.sharaf.*

/** Encodes eligible response bodies with the best of `settings.encoders` that the request accepts.
  *
  * The encoder with the highest `Accept-Encoding` quality wins; ties go to the encoder listed first. A coding the
  * request does not name gets the quality of `*`, or is not acceptable when `*` is absent too. Requests without
  * `Accept-Encoding` get the identity body.
  */
final class CompressionHandler(settings: CompressionSettings, next: SharafHandler) extends SharafHandler {
  private val acceptEncodingHeader = HttpString(HeaderNames.AcceptEncoding)
  private val acceptRangesHeader = HttpString(HeaderNames.AcceptRanges)
  private val cacheControlHeader = HttpString(HeaderNames.CacheControl)
  private val contentEncodingHeader = HttpString(HeaderNames.ContentEncoding)
  private val contentLengthHeader = HttpString(HeaderNames.ContentLength)
  private val contentTypeHeader = HttpString(HeaderNames.ContentType)
  private val etagHeader = HttpString(HeaderNames.Etag)
  private val varyHeader = HttpString(HeaderNames.Vary)
  private val encoders: Array[ContentEncoder] = settings.encoders.toArray

  override def handle(context: RequestContext): Response[?] = {
    val response = next.handle(context)
    val bodyHeaders = response.body.toSeq.flatMap(response.rw.headers)
    if !hasCompressibleBody(response, bodyHeaders) then response
    else {
      val currentVary = response.headerUpdates.effective(varyHeader, bodyHeaders).getOrElse(Seq.empty)
      val updatedVary =
        if variesOnAcceptEncoding(currentVary) then currentVary
        else currentVary.appended("Accept-Encoding")
      val variedResponse =
        if updatedVary == currentVary then response
        else response.settingHeader(varyHeader, updatedVary)
      val encoder = selectEncoder(context.request.headerValues(acceptEncodingHeader))
      if encoder == null then variedResponse
      else {
        val encodedBody = variedResponse.mapBody { (value, writer) =>
          val body: EncodedBody = (
            headers = bodyHeaders,
            writeTo = output => encoder.encode(output)(writer.write(value, _))
          )
          body
        }
        val encoded = encodedBody
          .removingHeader(contentLengthHeader)
          // Ranges are served from the identity bytes, which no longer match this encoded body.
          .removingHeader(acceptRangesHeader)
          .settingHeader(contentEncodingHeader, encoder.name)
        // The encoded bytes differ from the identity ones, so a strong tag would be a false promise (e.g. to If-Range).
        response.headerUpdates.effective(etagHeader, bodyHeaders) match {
          case Some(tags) if tags.nonEmpty => encoded.settingHeader(etagHeader, tags.map(ETags.weaken))
          case _                           => encoded
        }
      }
    }
  }

  private def hasCompressibleBody(response: Response[?], bodyHeaders: Seq[(HttpString, Seq[String])]): Boolean = {
    val hasBody = response.body.nonEmpty &&
      response.status.code != 204 &&
      response.status.code != 205 &&
      response.status.code != 206 && // Content-Range describes the identity bytes
      response.status.code != 304
    val contentType = headerValues(contentTypeHeader, response, bodyHeaders).headOption
    val hasContentEncoding = headerValues(contentEncodingHeader, response, bodyHeaders).nonEmpty
    val noTransform = headerValues(cacheControlHeader, response, bodyHeaders).exists { value =>
      value.toLowerCase(Locale.ROOT).contains("no-transform")
    }
    hasBody && !hasContentEncoding && !noTransform && contentType.exists(settings.isCompressibleMediaType)
  }

  private def headerValues(
      name: HttpString,
      response: Response[?],
      bodyHeaders: Seq[(HttpString, Seq[String])]
  ): Seq[String] =
    response.headerUpdates
      .effective(name, bodyHeaders)
      .getOrElse(Seq.empty)
      .map(_.trim)
      .filter(_.nonEmpty)

  /** The accepted encoder with the highest quality, or null when none is acceptable. */
  private def selectEncoder(values: Option[Seq[String]]): ContentEncoder = {
    // -1 marks a coding the request does not name.
    val qualities = Array.fill(encoders.length)(-1.0)
    var wildcardQuality = -1.0
    values.foreach { headerValues =>
      headerValues.foreach { value =>
        value.split(',').foreach { token =>
          val parts = token.split(';').map(_.trim)
          val coding = parts.headOption.getOrElse("")
          val qualityParameter = parts.iterator
            .drop(1)
            .find(_.toLowerCase(Locale.ROOT).startsWith("q="))
          val quality = qualityParameter match {
            case None => 1.0
            case Some(parameter) =>
              parameter
                .drop(2)
                .toDoubleOption
                .map(q => q.max(0.0).min(1.0))
                .getOrElse(0.0)
          }
          if coding == "*" then wildcardQuality = quality
          else {
            var i = 0
            while i < encoders.length do {
              if encoders(i).name.equalsIgnoreCase(coding) then qualities(i) = quality
              i += 1
            }
          }
        }
      }
    }
    var selected: ContentEncoder = null
    var selectedQuality = 0.0
    var i = 0
    while i < encoders.length do {
      val quality = if qualities(i) >= 0.0 then qualities(i) else wildcardQuality
      if quality > selectedQuality then {
        selected = encoders(i)
        selectedQuality = quality
      }
      i += 1
    }
    selected
  }

  private def variesOnAcceptEncoding(values: Seq[String]): Boolean =
    values.exists { value =>
      value.split(',').exists { token =>
        val normalized = token.trim
        normalized == "*" || normalized.equalsIgnoreCase("Accept-Encoding")
      }
    }
}

private type EncodedBody = (
    headers: Seq[(HttpString, Seq[String])],
    writeTo: OutputStream => Unit
)

private given ResponseWritable[EncodedBody] with {
  override def write(value: EncodedBody, outputStream: OutputStream): Unit =
    value.writeTo(outputStream)

  override def headers(value: EncodedBody): Seq[(HttpString, Seq[String])] =
    value.headers
}
