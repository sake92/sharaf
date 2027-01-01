package ba.sake.sharaf

import sttp.model.StatusCode

final class Response[T] private (
    val status: StatusCode,
    private[sharaf] val headerUpdates: HeaderUpdates,
    private[sharaf] val cookieUpdates: CookieUpdates,
    val body: Option[T]
)(using val rw: ResponseWritable[T]) {

  def withStatus(status: StatusCode): Response[T] =
    copy(status = status)

  def settingHeaders(headers: Seq[(HttpString, Seq[String])]): Response[T] =
    headers.foldLeft(this) { case (res, (name, values)) =>
      res.settingHeader(name, values)
    }
  def settingHeader(name: HttpString, values: Seq[String]): Response[T] =
    copy(headerUpdates = headerUpdates.setting(name, values))
  def settingHeader(name: String, values: Seq[String]): Response[T] =
    settingHeader(HttpString(name), values)
  def settingHeader(name: HttpString, value: String): Response[T] =
    copy(headerUpdates = headerUpdates.setting(name, value))
  def settingHeader(name: String, value: String): Response[T] =
    settingHeader(HttpString(name), value)
  def removingHeader(name: HttpString): Response[T] =
    copy(headerUpdates = headerUpdates.removing(name))
  def removingHeader(name: String): Response[T] =
    removingHeader(HttpString(name))

  def settingCookie(value: Cookie): Response[T] =
    copy(cookieUpdates = cookieUpdates.setting(value))
  def removingCookie(name: String): Response[T] =
    copy(cookieUpdates = cookieUpdates.removing(name))

  def withBody[T2: ResponseWritable](body: T2): Response[T2] =
    copy(body = Some(body))

  /** Replaces the body while preserving response metadata. Used by body-transforming middleware. */
  private[sharaf] def mapBody[T2: ResponseWritable](transform: (T, ResponseWritable[T]) => T2): Response[T2] =
    copy(body = body.map(value => transform(value, rw)))

  private def copy[T2](
      status: StatusCode = status,
      headerUpdates: HeaderUpdates = headerUpdates,
      cookieUpdates: CookieUpdates = cookieUpdates,
      body: Option[T2] = body
  )(using ResponseWritable[T2]) = new Response(status, headerUpdates, cookieUpdates, body)

  override def toString(): String =
    s"Response(status=$status, headerUpdates=${headerUpdates}, cookieUpdates=${cookieUpdates}, body=...)"
}

object Response {

  private val LocationHeader = HttpString("Location")

  private val DefaultHeaders = HeaderUpdates(
    Seq(HeaderUpdate.Set(HttpString("X-Content-Type-Options"), Seq("nosniff")))
  )

  /** The default response includes a nosniff header, which applications can override or remove. */
  val default: Response[String] =
    new Response[String](StatusCode.Ok, DefaultHeaders, CookieUpdates(Seq.empty), None)

  def withStatus(status: StatusCode): Response[String] =
    default.withStatus(status)

  def settingHeader(name: HttpString, values: Seq[String]): Response[String] =
    default.settingHeader(name, values)
  def settingHeader(name: String, values: Seq[String]): Response[String] =
    default.settingHeader(name, values)
  def settingHeader(name: HttpString, value: String): Response[String] =
    default.settingHeader(name, Seq(value))
  def settingHeader(name: String, value: String): Response[String] =
    default.settingHeader(name, value)
  def removingHeader(name: HttpString): Response[String] =
    default.removingHeader(name)
  def removingHeader(name: String): Response[String] =
    default.removingHeader(name)

  def settingCookie(value: Cookie): Response[String] =
    default.settingCookie(value)
  def removingCookie(name: String): Response[String] =
    default.removingCookie(name)

  def withBody[T: ResponseWritable](body: T): Response[T] =
    default.withBody(body)

  /** Upgrades the connection to a WebSocket; `handle` runs after this response is sent, until it returns or throws. The
    * session, flash and request ID are not available in it, so read them before.
    *
    * Browser requests from other origins are rejected, see [[WebSocketSettings.withAllowedOrigins]].
    */
  def webSocket(handle: WebSocket => Unit)(using Request): Response[WebSocketUpgrade] =
    webSocket(WebSocketSettings.default)(handle)

  def webSocket(settings: WebSocketSettings)(handle: WebSocket => Unit)(using
      request: Request
  ): Response[WebSocketUpgrade] = {
    WebSocketUpgrade.checkOrigin(request, settings)
    default.withStatus(StatusCode.SwitchingProtocols).withBody(new WebSocketUpgrade(settings, handle))
  }

  def withBodyOpt[T2: ResponseWritable](body: Option[T2], name: String): Response[T2] = body match
    case Some(value) => withBody(value)
    case None        => throw exceptions.NotFoundException(name)

  /** `303 See Other` to `location`: the client follows it with a GET, as after a form POST. */
  def redirect(location: String): Response[String] =
    default.withStatus(StatusCode.SeeOther).settingHeader(LocationHeader, location)

  /** `301 Moved Permanently` to `location`, for URLs that moved for good. Browsers may cache it indefinitely. */
  def redirectPermanent(location: String): Response[String] =
    default.withStatus(StatusCode.MovedPermanently).settingHeader(LocationHeader, location)

}
