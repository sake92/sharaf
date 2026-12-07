package ba.sake.sharaf

import java.io.{ByteArrayOutputStream, InputStream}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.formson.{FormDataMap, InvalidFormDataException, parseFormDataMap}
import ba.sake.querson.{InvalidQueryStringException, parseQueryStringMap}
import ba.sake.sharaf.exceptions.{BadRequestException, PayloadTooLargeException}

/** Internal parsing of raw query strings and URL-encoded forms, never paths or whole URLs. */
private[sharaf] object UrlEncoded {
  private val FormMediaType = "application/x-www-form-urlencoded"

  /** Whether the media type before any `;` parameters is urlencoded form data, trimmed as `String.trim` does and
    * ignoring case. Runs on every request body read, so it compares in place without substrings.
    */
  def isForm(contentType: String): Boolean = {
    var end = contentType.indexOf(';')
    if end < 0 then end = contentType.length
    var start = 0
    while start < end && contentType.charAt(start) <= ' ' do start += 1
    while end > start && contentType.charAt(end - 1) <= ' ' do end -= 1
    end - start == FormMediaType.length && contentType.regionMatches(true, start, FormMediaType, 0, end - start)
  }

  def readFormBody(input: InputStream, maxFormBytes: Int): String = {
    val output = new ByteArrayOutputStream()
    val buffer = new Array[Byte](8192)
    var done = false
    while !done do {
      val allowed = math.min(buffer.length, maxFormBytes - output.size() + 1)
      val count = input.read(buffer, 0, allowed)
      if count < 0 then done = true
      else if count > 0 then {
        if count > maxFormBytes - output.size() then throw PayloadTooLargeException("URL-encoded form limit exceeded")
        output.write(buffer, 0, count)
      }
    }
    new String(output.toByteArray, UTF_8)
  }

  /** Decodes a raw query string with Querson; a malformed escape or more than `maxParams` params is a bad request. */
  def query(raw: String, maxParams: Int = BodyLimits.default.maxQueryParams): Map[String, Seq[String]] =
    try raw.parseQueryStringMap(maxParams)
    catch case e: InvalidQueryStringException => throw BadRequestException(e.getMessage)

  /** Decodes a raw URL-encoded form with Formson; a malformed escape or more than `maxParams` params is a bad request. */
  def form(raw: String, maxParams: Int = BodyLimits.default.maxFormParams): FormDataMap =
    try raw.parseFormDataMap(maxParams)
    catch case e: InvalidFormDataException => throw BadRequestException(e.getMessage)
}
