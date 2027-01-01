package ba.sake.sharaf.htmx

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import scala.util.Try

import ba.sake.sharaf.Request
import ba.sake.sharaf.htmx.RequestHeaders as Hx

extension (req: Request) {

  /** @return
    *   true if it is an HTMX request
    */
  def isHtmx: Boolean =
    val headerValueOpt = req.headers.get(Hx.Request).flatMap(_.headOption)
    headerValueOpt == Some("true")

  /** Whether to answer with a fragment instead of the full page. htmx 4 says so in the `HX-Request-Type` header. For
    * htmx 2, it is every htmx request except boosted and history restoration ones.
    *
    * Send `Vary: HX-Request, HX-Request-Type` when the response depends on this.
    *
    * @return
    *   true if it is an HTMX request whose response is swapped into a part of the page
    */
  def isHtmxPartial: Boolean =
    isHtmx && (req.headers.get(Hx.RequestType).flatMap(_.headOption) match
      case Some(requestType) => requestType == "partial"
      case None              => !isHtmxBoosted && !isHtmxHistoryRestore)

  /** @return
    *   true if it is via an element using hx-boost
    */
  def isHtmxBoosted: Boolean =
    val headerValueOpt = req.headers.get(Hx.Boosted).flatMap(_.headOption)
    headerValueOpt == Some("true")

  /** @return
    *   the current URL of the browser, or empty string if not HTMX request
    */
  def htmxCurrentURL: String =
    val headerValueOpt = req.headers.get(Hx.CurrentURL).flatMap(_.headOption)
    headerValueOpt.getOrElse("")

  /** @return
    *   true if the request is for history restoration: after a miss in the local history cache in htmx 2, always in
    *   htmx 4. The response must be the full page
    */
  def isHtmxHistoryRestore: Boolean =
    val headerValueOpt = req.headers.get(Hx.HistoryRestoreRequest).flatMap(_.headOption)
    headerValueOpt == Some("true")

  /** @return
    *   the user response to an hx-prompt, or empty string. htmx 4 needs the `hx-prompt` extension for it
    */
  def htmxPrompt: String =
    val value = req.headers.get(Hx.Prompt).flatMap(_.headOption).getOrElse("")
    if isHtmx4 then decodeUri(value) else value

  /** @return
    *   the id of the target element if it exists
    */
  def htmxTarget: Option[String] =
    val targetOpt = req.headers.get(Hx.Target).flatMap(_.headOption)
    if isHtmx4 then targetOpt.flatMap(identifierId) else targetOpt

  /** @return
    *   the name of the triggered element if it exists. Always empty for htmx 4, which does not send it
    */
  def htmxTriggerName: Option[String] =
    req.headers.get(Hx.TriggerName).flatMap(_.headOption)

  /** @return
    *   the id of the triggered element if it exists
    */
  def htmxTriggerId: Option[String] =
    req.headers
      .get(Hx.Trigger)
      .flatMap(_.headOption)
      .orElse(req.headers.get(Hx.Source).flatMap(_.headOption).flatMap(identifierId))

  // only htmx 4 sends HX-Source, and it always does
  private def isHtmx4: Boolean = req.headers.contains(Hx.Source)
}

/** The id from htmx 4's `tag#id`, where the id is URI-encoded and missing if the element has none. */
private def identifierId(identifier: String): Option[String] =
  identifier.split("#", 2).lift(1).map(decodeUri)

/** Reverses JavaScript's encodeURI, which leaves "+" as is. A malformed value is returned unchanged. */
private def decodeUri(value: String): String =
  Try(URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8)).getOrElse(value)
