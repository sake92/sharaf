package ba.sake.sharaf.handlers

import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.RejectedException
import ba.sake.sharaf.session.{Csrf, Session}

/** Rejects POST, PUT, PATCH and DELETE requests without the session's [[Csrf.token]], sent in the `X-CSRF-Token`
  * header or the `_csrf` form field. Must be inside [[SharafHandler.sessions]].
  *
  * @param exempt
  *   requests that are not checked, e.g. an API authenticated with bearer tokens instead of cookies
  */
final class CsrfHandler(next: SharafHandler, exempt: RequestContext => Boolean) extends SharafHandler {

  override def handle(context: RequestContext): Response[?] = {
    val method = context.params.method
    val unsafe =
      method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH || method == HttpMethod.DELETE
    if unsafe && !exempt(context) then {
      val session = Session.current
      val sent = context.request
        .headerValues(Csrf.Header)
        .flatMap(_.headOption)
        .orElse(formToken(context.request))
      if !sent.exists(Csrf.isValid(session, _)) then throw RejectedException("Invalid CSRF token")
    }
    next.handle(context)
  }

  /** The `_csrf` field, read only from form bodies. The parsed form is cached, so routes read it again for free. */
  private def formToken(request: Request): Option[String] = {
    val contentType = request.headerValues(HttpString("Content-Type")).flatMap(_.headOption).getOrElse("")
    if UrlEncoded.isForm(contentType) || Multipart.isMultipart(contentType) then
      request.bodyFormRaw.get(Csrf.FieldName).flatMap(_.collectFirst { case ba.sake.formson.FormValue.Str(v) => v })
    else None
  }
}
