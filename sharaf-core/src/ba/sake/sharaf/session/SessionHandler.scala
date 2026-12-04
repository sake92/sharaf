package ba.sake.sharaf.session

import java.time.Instant
import scala.util.control.NonFatal
import ba.sake.sharaf.*

/** A [[SharafHandler]] decorator that provides session management.
  *
  * On each request:
  *   1. Reads the session-ID cookie from the incoming request. 2. Loads an existing session from the store. Without
  *      one, a new session is created only when the request sets a value or needs the session ID, so requests that
  *      store nothing leave nothing in the store and get no cookie. 3. Makes the session available via
  *      [[Session.current]] for the duration of the request. 4. After the inner handler returns, deletes the [[Flash]]
  *      messages it read, persists the session and sets the session cookie. A cookie that named no valid session is
  *      cleared when no session was created.
  *
  * If [[Session.invalidate]] was called during the request the session is deleted and the cookie is removed from the
  * response.
  *
  * If [[Session.regenerate]] was called (recommended after login to prevent session fixation) the old session is
  * deleted and a new ID is issued.
  */
final class SessionHandler(
    store: SessionStore,
    config: SessionConfig,
    next: SharafHandler
) extends SharafHandler {

  override def handle(context: RequestContext): Response[?] = {
    val sessionId = context.request.cookies.find(_.name == config.cookieName).map(_.value)
    val requestSession: Session = sessionId.flatMap(id => store.load(id)) match {
      case Some(loaded) =>
        loaded.touch()
        loaded
      case None => LazySession(store)
    }

    SessionHolder.set(requestSession)
    val res =
      try next.handle(context)
      catch
        case NonFatal(error) =>
          LazySession.resolve(requestSession).filter(_.isInvalid).foreach { session =>
            try {
              store.delete(session.id)
              session.previousId.foreach(store.delete)
            } catch case NonFatal(cleanup) => error.addSuppressed(cleanup)
          }
          throw error
      finally SessionHolder.clear()

    LazySession.resolve(requestSession) match {
      case None =>
        if sessionId.isDefined then res.settingCookie(expiredCookie) else res
      case Some(session) if session.isInvalid =>
        store.delete(session.id)
        session.previousId.foreach(store.delete)
        res.settingCookie(expiredCookie)
      case Some(session) =>
        saveAndSetCookie(session, res)
    }
  }

  private def expiredCookie: Cookie =
    Cookie(config.cookieName, "", path = Some(config.cookiePath), expires = Some(Instant.EPOCH))

  private def saveAndSetCookie(session: Session, res: Response[?]): Response[?] = {
    Flash.endRequest(session)
    store.save(session)
    if session.isRegenerated then session.previousId.foreach(store.delete)
    val maxAgeSeconds = config.maxAge.map(_.getSeconds.toInt)
    res.settingCookie(
      Cookie(
        name = config.cookieName,
        value = session.id, // always the session ID
        path = Some(config.cookiePath),
        maxAge = maxAgeSeconds,
        secure = config.secure,
        httpOnly = config.httpOnly,
        sameSite = true,
        sameSiteMode = Some(config.sameSite)
      )
    )
  }
}
