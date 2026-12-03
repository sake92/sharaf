package ba.sake.sharaf

import scribe.mdc.MDC

/** The ID of the request being handled, set by [[SharafHandler.accessLog]].
  *
  * The ID is also in Scribe's MDC under [[RequestId.MdcKey]], so every Scribe log line written while handling the
  * request shows it.
  */
object RequestId {

  val MdcKey = "requestId"

  val Header: HttpString = HttpString("X-Request-Id")

  /** The current request's ID, or `None` outside [[SharafHandler.accessLog]]. */
  def current: Option[String] =
    MDC.get(MdcKey).map(_.toString)

  /** A random 16-character hex ID. */
  private[sharaf] def generate(): String = {
    val hex = java.lang.Long.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextLong())
    "0" * (16 - hex.length) + hex
  }

  /** Accepts a client-supplied ID only if it is short and made of safe characters, so it cannot forge log lines. */
  private[sharaf] def isValid(id: String): Boolean =
    id.nonEmpty && id.length <= 128 && id.forall(c => c.isLetterOrDigit && c < 128 || c == '-' || c == '_' || c == '.')
}
