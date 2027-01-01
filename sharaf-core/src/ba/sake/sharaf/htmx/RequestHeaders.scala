package ba.sake.sharaf.htmx

import ba.sake.sharaf.HttpString

object RequestHeaders {

  /** indicates that the request is via an element using hx-boost */
  val Boosted = HttpString("HX-Boosted")

  /** the current URL of the browser */
  val CurrentURL = HttpString("HX-Current-URL")

  /** "true" if the request is for history restoration after a miss in the local history cache */
  val HistoryRestoreRequest = HttpString("HX-History-Restore-Request")

  /** the user response to an hx-prompt. In htmx 4 it needs the `hx-prompt` extension, and it is URI-encoded */
  val Prompt = HttpString("HX-Prompt")

  /** always "true" */
  val Request = HttpString("HX-Request")

  /** htmx 4: "partial" if the response is swapped into a part of the page, "full" if htmx expects the whole page: the
    * target is `<body>` (e.g. hx-boost and history restoration) or hx-select is used
    */
  val RequestType = HttpString("HX-Request-Type")

  /** htmx 4: the triggered element, as `tag#id`, or `tag` if it has no id */
  val Source = HttpString("HX-Source")

  /** the target element: its id in htmx 2, `tag#id` (or `tag` if it has no id) in htmx 4 */
  val Target = HttpString("HX-Target")

  /** the name of the triggered element if it exists. Not sent by htmx 4 */
  val TriggerName = HttpString("HX-Trigger-Name")

  /** the id of the triggered element if it exists. Not sent by htmx 4, see [[Source]] */
  val Trigger = HttpString("HX-Trigger")

}
