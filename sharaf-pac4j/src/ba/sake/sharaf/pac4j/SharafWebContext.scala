package ba.sake.sharaf.pac4j

import java.net.{URI, URLEncoder}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Instant
import java.util.{Collection as JCollection, Map as JMap, Optional}
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import scala.jdk.OptionConverters.*
import sttp.model.MediaType
import org.pac4j.core.context.{Cookie as Pac4jCookie, WebContext, WebContextFactory}
import ba.sake.formson.FormValue
import ba.sake.sharaf.{Cookie, HttpMethod, HttpString, Request, RequestContext, Response}
import ba.sake.sharaf.exceptions.UnsupportedMediaTypeException

/** Adapts a Sharaf [[Request]] to pac4j's [[WebContext]].
  *
  * Scheme, host and port are taken from `fullUrl`, so they always agree with each other. Response changes requested by
  * pac4j (cookies, headers) are buffered and applied to a Sharaf [[Response]] with [[supplementResponse]].
  */
final class SharafWebContext(
    val request: Request,
    val fullUrl: String,
    val method: HttpMethod
) extends WebContext:

  private val uri = URI(fullUrl)

  private val requestAttributes = mutable.HashMap.empty[String, AnyRef]
  private val responseCookies = mutable.ArrayBuffer.empty[Cookie]
  private val responseHeaders = mutable.LinkedHashMap.empty[HttpString, String]

  /** Applies the buffered response cookies and headers to `res`, then clears them, so calling it more than once never
    * duplicates a `Set-Cookie`.
    */
  def supplementResponse(res: Response[?]): Response[?] =
    val withCookies = responseCookies.foldLeft(res)(_.settingCookie(_))
    val supplemented = responseHeaders.foldLeft(withCookies) { case (r, (name, value)) => r.settingHeader(name, value) }
    responseCookies.clear()
    responseHeaders.clear()
    supplemented

  /** Turns the value returned by a pac4j logic into a supplemented [[Response]]. */
  private[pac4j] def toResponse(pac4jResult: AnyRef, fallback: => Response[?]): Response[?] =
    pac4jResult match
      case res: Response[?] => supplementResponse(res)
      case _                => supplementResponse(fallback)

  /* request */

  override def getRequestMethod(): String = method.name

  override def getFullRequestURL(): String = fullUrl

  override def getScheme(): String = uri.getScheme

  override def isSecure(): Boolean = getScheme() == "https"

  override def getServerName(): String = uri.getHost

  override def getServerPort(): Int =
    if uri.getPort != -1 then uri.getPort
    else if isSecure() then 443
    else 80

  override def getPath(): String = uri.getPath

  override def getProtocol(): String = "HTTP/1.1"

  override def getQueryString(): Optional[String] = Option(uri.getRawQuery).toJava

  override def getRemoteAddr(): String =
    header("X-Forwarded-For").flatMap(_.split(',').headOption).map(_.trim).getOrElse("127.0.0.1")

  override def getRequestHeader(name: String): Optional[String] = header(name).toJava

  override def getCharacterEncoding(): Optional[String] =
    header("Content-Type").flatMap(MediaType.parse(_).toOption).flatMap(_.charset).toJava

  override def getRequestContent(): String = request.bodyString

  override def getRequestCookies(): JCollection[Pac4jCookie] =
    request.cookies.map(c => Pac4jCookie(c.name, c.value)).asJavaCollection

  override def getRequestParameters(): JMap[String, Array[String]] =
    parameters.view.mapValues(_.toArray).toMap.asJava

  override def getRequestParameter(name: String): Optional[String] =
    parameters.get(name).flatMap(_.headOption).toJava

  override def getRequestAttribute(name: String): Optional[AnyRef] = requestAttributes.get(name).toJava

  override def setRequestAttribute(name: String, value: AnyRef): Unit = requestAttributes(name) = value

  /* response */

  override def addResponseCookie(cookie: Pac4jCookie): Unit =
    responseCookies += SharafWebContext.toSharafCookie(cookie)

  override def setResponseHeader(name: String, value: String): Unit = responseHeaders(HttpString(name)) = value

  override def getResponseHeader(name: String): Optional[String] = responseHeaders.get(HttpString(name)).toJava

  override def setResponseContentType(contentType: String): Unit = setResponseHeader("Content-Type", contentType)

  /* helpers */

  private def header(name: String): Option[String] =
    request.headers.get(HttpString(name)).filter(_.nonEmpty).map(_.mkString(", "))

  /** Query parameters merged with url-encoded/multipart form fields; form fields win. */
  private lazy val parameters: Map[String, Seq[String]] =
    val formParams =
      try request.bodyFormRaw.view.mapValues(_.collect { case FormValue.Str(value) => value }).toMap
      catch case _: UnsupportedMediaTypeException => Map.empty
    request.queryParamsRaw ++ formParams

object SharafWebContext:

  /** pac4j [[WebContextFactory]] returning the context carried by [[SharafFrameworkParameters]]. */
  val factory: WebContextFactory = {
    case params: SharafFrameworkParameters => params.webContext
    case params =>
      throw IllegalArgumentException(s"Expected SharafFrameworkParameters, got ${params.getClass.getName}")
  }

  /** Reconstructs the absolute request URL from the `X-Forwarded-Proto`, `X-Forwarded-Host`, `X-Forwarded-Port` and
    * `Host` headers. The query string is kept exactly as received.
    *
    * Forwarded headers are trusted as sent, so put the app behind a proxy that sets or overwrites them.
    */
  def fullUrl(context: RequestContext): String =
    val headers = context.request.headers
    def first(name: String) =
      headers.get(HttpString(name)).flatMap(_.headOption).flatMap(_.split(',').headOption).map(_.trim)
    val scheme = first("X-Forwarded-Proto").getOrElse("http")
    val host = first("X-Forwarded-Host") match
      case Some(forwardedHost) =>
        val hasPort = forwardedHost.lastIndexOf(':') > forwardedHost.lastIndexOf(']')
        val defaultPort = if scheme == "https" then "443" else "80"
        first("X-Forwarded-Port").filter(port => !hasPort && port != defaultPort) match
          case Some(port) => s"$forwardedHost:$port"
          case None       => forwardedHost
      case None => first("Host").getOrElse("localhost")
    val path = context.params.path.segments.map(urlEncode(_).replace("+", "%20")).mkString("/", "/", "")
    context.request.queryStringRaw match
      case Some(query) => s"$scheme://$host$path?$query"
      case None        => s"$scheme://$host$path"

  private def urlEncode(s: String): String = URLEncoder.encode(s, UTF_8)

  private def toSharafCookie(cookie: Pac4jCookie): Cookie =
    val maxAge = cookie.getMaxAge
    Cookie(
      name = cookie.getName,
      value = cookie.getValue,
      path = Option(cookie.getPath),
      domain = Option(cookie.getDomain),
      maxAge = Option.when(maxAge >= 0)(maxAge), // -1 means a session cookie
      expires = Option.when(maxAge == 0)(Instant.EPOCH), // 0 means delete
      secure = cookie.isSecure,
      httpOnly = cookie.isHttpOnly,
      sameSite = cookie.getSameSitePolicy != null,
      sameSiteMode = Option(cookie.getSameSitePolicy)
    )
