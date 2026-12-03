package ba.sake.sharaf.handlers

import scala.util.control.NonFatal
import scribe.mdc.MDC
import ba.sake.sharaf.*

/** Logs one line per request with Scribe (`GET /customers 200 12ms`) and gives the request an ID.
  *
  * The ID comes from the request's `X-Request-Id` header when it is a safe value, or is generated. It is put in
  * Scribe's MDC while `next` runs (so every log line of the request shows it), readable with [[RequestId.current]], and
  * sent back in the `X-Request-Id` response header. The query string is not logged, because it can hold secrets.
  *
  * Lines go to the Scribe logger named [[AccessLogHandler.LoggerName]], so they can be filtered or sent elsewhere.
  */
final class AccessLogHandler(next: SharafHandler) extends SharafHandler {

  override def handle(context: RequestContext): Response[?] = {
    val requestId = context.request
      .headerValues(RequestId.Header)
      .flatMap(_.headOption)
      .filter(RequestId.isValid)
      .getOrElse(RequestId.generate())
    val method = context.params.method
    val path = context.request.rawPath
    val started = System.nanoTime()
    MDC { mdc =>
      mdc(RequestId.MdcKey) = requestId
      val response =
        try next.handle(context)
        catch {
          case NonFatal(error) =>
            scribe.Logger(AccessLogHandler.LoggerName).info(s"$method $path failed with ${error.getClass.getSimpleName} in ${elapsedMillis(started)}ms")
            throw error
        }
      scribe.Logger(AccessLogHandler.LoggerName).info(s"$method $path ${response.status.code} ${elapsedMillis(started)}ms")
      val bodyHeaders = response.body.toSeq.flatMap(response.rw.headers)
      if response.headerUpdates.mentions(RequestId.Header, bodyHeaders) then response
      else response.settingHeader(RequestId.Header, requestId)
    }
  }

  private def elapsedMillis(started: Long): Long =
    (System.nanoTime() - started) / 1_000_000
}

object AccessLogHandler {
  val LoggerName = "ba.sake.sharaf.AccessLog"
}
