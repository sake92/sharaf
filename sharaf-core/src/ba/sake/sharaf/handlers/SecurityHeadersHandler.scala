package ba.sake.sharaf.handlers

import ba.sake.sharaf.*

/** Adds the headers from `settings` to every response from `next`, unless the response already sets or removes that
  * header.
  */
final class SecurityHeadersHandler(settings: SecurityHeadersSettings, next: SharafHandler) extends SharafHandler {
  private val headers = settings.headers

  override def handle(context: RequestContext): Response[?] = {
    val response = next.handle(context)
    val bodyHeaders = response.body.toSeq.flatMap(response.rw.headers)
    headers.foldLeft(response) { (res, header) =>
      if res.headerUpdates.mentions(header.name, bodyHeaders) then res
      else res.settingHeader(header.name, header.value)
    }
  }
}
