package ba.sake.sharaf

import java.io.InputStream
import java.nio.charset.StandardCharsets.UTF_8
import scala.NamedTuple.AnyNamedTuple
import ba.sake.tupson.*
import ba.sake.formson.*
import ba.sake.querson.*
import ba.sake.validson.*
import ba.sake.sharaf.exceptions.*

trait Request {

  def headers: Map[HttpString, Seq[String]]

  private[sharaf] def headerValues(name: HttpString): Option[Seq[String]] =
    headers.get(name)

  def cookies: Seq[Cookie] =
    CookieHeaders.parse(headers.getOrElse(HttpString("Cookie"), Seq.empty))

  /** The request path as the client sent it: percent-encoded, without the query, keeping any trailing `/`.
    *
    * Unlike the routing [[ba.sake.sharaf.routing.Path]], it also keeps any mount prefix the server consumed.
    */
  def rawPath: String

  def queryParamsRaw: Map[String, Seq[String]]

  /** The query string as received, without the leading `?`; `None` when the URL has no query.
    *
    * Server adapters return the exact bytes the client sent. The default re-encodes [[queryParamsRaw]], so it may differ
    * in encoding and parameter order.
    */
  def queryStringRaw: Option[String] =
    val encoded = queryParamsRaw.toSeq
      .flatMap((name, values) => values.map(value => s"${Request.urlEncode(name)}=${Request.urlEncode(value)}"))
      .mkString("&")
    Option.when(encoded.nonEmpty)(encoded)

  // must be a Product (case class)
  final def queryParams[T <: Product | AnyNamedTuple: QueryStringRW]: T =
    try queryParamsRaw.parseQueryString[T]()
    catch case e: QuersonException => throw RequestHandlingException(e)

  final def queryParamsValidated[T <: Product | AnyNamedTuple: QueryStringRW: Validator]: T =
    try queryParams[T].validateOrThrow
    catch case e: ValidsonException => throw RequestHandlingException(e)

  /** The single-use request body, after HTTP framing has been decoded.
    * Consume it within this request and use it instead of the text, JSON or form readers.
    * Application-defined request implementations must override this method to support binary reads.
    */
  def bodyInputStream: InputStream =
    throw new UnsupportedOperationException("This request implementation does not expose a body input stream")

  /** Size limits for the body readers. Adapters return the limits their server was configured with. */
  def bodyLimits: BodyLimits = BodyLimits.default

  private lazy val bodyContentType: String =
    headerValues(Request.ContentTypeHeader).flatMap(_.headOption).getOrElse("")

  private[sharaf] def readUrlEncodedBody(input: InputStream): String =
    UrlEncoded.readFormBody(input, bodyLimits.maxFormBytes)

  private lazy val decodedBodyString: String = {
    val input = bodyInputStream
    if UrlEncoded.isForm(bodyContentType) then readUrlEncodedBody(input)
    else {
      val declared = BodyBytes.declaredLength(headerValues(Request.ContentLengthHeader))
      new String(BodyBytes.read(input, declared, bodyLimits.maxBodyBytes), UTF_8)
    }
  }

  def bodyString: String = decodedBodyString

  def bodyJsonRaw: Json = bodyJson[Json]

  final def bodyJson[T: JsonRW]: T =
    try bodyString.parseJson[T]
    catch case e: TupsonException => throw RequestHandlingException(e)

  final def bodyJsonValidated[T: JsonRW: Validator]: T =
    try bodyJson[T].validateOrThrow
    catch case e: ValidsonException => throw RequestHandlingException(e)

  /** Reads newline-delimited JSON (NDJSON) lazily, one value per `next()`, so a large body is never in memory at once.
    *
    * Invalid JSON throws a [[RequestHandlingException]] when the iterator reaches it, after the values before it were
    * returned. It reads [[bodyInputStream]]: consume it once, within this request. [[bodyLimits]] do not apply.
    */
  final def bodyJsonLines[T: JsonRW]: Iterator[T] = {
    val values = bodyInputStream.parseJsonLines[T]
    new Iterator[T] {
      override def hasNext: Boolean = orBadRequest(values.hasNext)
      override def next(): T = orBadRequest(values.next())

      private inline def orBadRequest[A](inline read: A): A =
        try read
        catch case e: TupsonException => throw RequestHandlingException(e)
    }
  }

  private[sharaf] def readMultipartForm(contentType: String): FormDataMap =
    throw UnsupportedMediaTypeException("Expected application/x-www-form-urlencoded or multipart/form-data")

  private lazy val decodedBodyForm: FormDataMap = {
    val contentType = bodyContentType
    if Multipart.isMultipart(contentType) then readMultipartForm(contentType)
    else if UrlEncoded.isForm(contentType) then UrlEncoded.form(bodyString, bodyLimits.maxFormParams)
    else throw UnsupportedMediaTypeException("Expected application/x-www-form-urlencoded or multipart/form-data")
  }

  def bodyFormRaw: FormDataMap = decodedBodyForm

  // must be a Product (case class)
  final def bodyForm[T <: Product | AnyNamedTuple: FormDataRW]: T =
    try bodyFormRaw.parseFormData[T]()
    catch case e: FormsonException => throw RequestHandlingException(e)

  final def bodyFormValidated[T <: Product | AnyNamedTuple: FormDataRW: Validator]: T =
    try bodyForm[T].validateOrThrow
    catch case e: ValidsonException => throw RequestHandlingException(e)

  /** Parses and validates the form without throwing for invalid input: the result keeps the submitted values and the
    * field errors, so an HTML form can be shown again. See [[FormState]].
    */
  final def bodyFormState[T <: Product | AnyNamedTuple: FormDataRW: Validator]: FormState[T] =
    try FormState.parse[T](bodyFormRaw)
    catch case e: FormsonException => throw RequestHandlingException(e)

}

/** Enables multipart parsing for adapters that clean up uploads after response serialization. */
private[sharaf] trait MultipartRequest extends Request {
  private var multipartUploads: Option[MultipartUploads] = None

  private[sharaf] final def closeUploads(): Unit = multipartUploads.foreach(_.close())

  private[sharaf] override def readMultipartForm(contentType: String): FormDataMap =
    parseMultipartForm(bodyInputStream, contentType)

  private[sharaf] final def parseMultipartForm(input: InputStream, contentType: String): FormDataMap = {
    val uploads = multipartUploads.getOrElse {
      val created = new MultipartUploads
      multipartUploads = Some(created)
      created
    }
    val limits = bodyLimits
    Multipart.parse(
      input,
      contentType,
      uploads,
      Multipart.Limits(bodyBytes = limits.maxMultipartBytes, fileBytes = limits.maxFileBytes)
    )
  }
}

object Request {
  private val ContentTypeHeader = HttpString("Content-Type")
  private val ContentLengthHeader = HttpString("Content-Length")

  def current[Req <: Request](using req: Req): Req = req

  private def urlEncode(s: String): String =
    java.net.URLEncoder.encode(s, UTF_8).replace("+", "%20")
}
