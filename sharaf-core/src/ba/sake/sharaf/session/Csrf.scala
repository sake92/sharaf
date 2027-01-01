package ba.sake.sharaf.session

import ba.sake.sharaf.HttpString

/** CSRF tokens for HTML forms and htmx requests, checked by [[ba.sake.sharaf.SharafHandler.csrf]].
  *
  * Put the token in every form that changes state, and send it as a header from htmx (`hx-headers` without `:inherited` in
  * htmx 2):
  * {{{
  * <form method="POST" action="/customers">
  *   <input type="hidden" name="_csrf" value="${Csrf.token}">
  *   ...
  * </form>
  *
  * <body hx-headers:inherited='{"X-CSRF-Token": "${Csrf.token}"}'>
  * }}}
  *
  * The token is stored in the session, together with the session ID it was issued for, so regenerating the session
  * (after login) issues a new token.
  */
object Csrf {

  /** The form field that carries the token. */
  val FieldName = "_csrf"

  /** The request header that carries the token. */
  val Header: HttpString = HttpString("X-CSRF-Token")

  private[sharaf] val SessionKey = "sharaf.csrf"

  /** The current session's token, created on first use. */
  def token: String = {
    val session = Session.current
    current(session).getOrElse {
      val created = SecureSessionId.generate() + SecureSessionId.generate()
      session.set(SessionKey, Map("sessionId" -> session.id, "token" -> created))
      created
    }
  }

  /** Whether `candidate` is the current session's token, compared in constant time. */
  private[sharaf] def isValid(session: Session, candidate: String): Boolean =
    current(session).exists(expected => constantTimeEquals(expected, candidate))

  private def current(session: Session): Option[String] =
    session
      .getOpt[Map[String, String]](SessionKey)
      .filter(_.get("sessionId").contains(session.id))
      .flatMap(_.get("token"))

  private def constantTimeEquals(a: String, b: String): Boolean = {
    var diff = a.length ^ b.length
    var i = 0
    while i < a.length do {
      diff |= a.charAt(i) ^ (if i < b.length then b.charAt(i) else 0)
      i += 1
    }
    diff == 0
  }
}
