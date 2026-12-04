package ba.sake.sharaf.pac4j

import java.util.Collection as JCollection
import scala.jdk.CollectionConverters.*
import org.pac4j.core.context.WebContext
import org.pac4j.core.context.session.SessionStore as Pac4jSessionStore
import org.pac4j.core.engine.SecurityGrantedAccessAdapter
import org.pac4j.core.profile.UserProfile
import ba.sake.sharaf.{Cookie, HttpMethod, RequestContext, Response, SharafHandler}
import ba.sake.sharaf.session.{LazySession, NoOpSessionStore, SessionConfig, SessionHolder}

object Pac4jSecurityHandler:
  private[pac4j] val currentProfiles = new ThreadLocal[List[UserProfile]]()

/** A [[SharafHandler]] decorator that applies pac4j security, handles callbacks/logouts, AND manages session lifecycle
  * — all in one handler.
  */
final class Pac4jSecurityHandler(
    securityConfig: Pac4jSecurityConfig,
    next: SharafHandler
) extends SharafHandler:

  private val callbackHandler = Pac4jCallbackHandler(securityConfig)
  private val logoutHandler = Pac4jLogoutHandler(securityConfig)

  private val sessionCookieConfig =
    SessionConfig.default
      .withSecure(securityConfig.secureSessionCookie)
      .withSameSite("Lax")

  override def handle(context: RequestContext): Response[?] =
    loadSession(context)
    try
      val params = SharafFrameworkParameters(context)
      val path = params.webContext.getPath()
      val result =
        if securityConfig.callbackPath.contains(path) then callbackHandler.perform(params)
        else if securityConfig.logoutPath.contains(path) && params.method == HttpMethod.POST then
          logoutHandler.perform(params)
        else performSecurity(context, params)
      saveSession(params.webContext.toResponse(result, Response.default))
    finally
      Pac4jSecurityHandler.currentProfiles.remove()
      SessionHolder.clear()

  private def performSecurity(context: RequestContext, params: SharafFrameworkParameters): AnyRef =
    val accessGranted: SecurityGrantedAccessAdapter =
      (_: WebContext, _: Pac4jSessionStore, profiles: JCollection[UserProfile]) =>
        Pac4jSecurityHandler.currentProfiles.set(profiles.asScala.toList)
        next.handle(context)
    val config = securityConfig.pac4jConfig
    config.getSecurityLogic.perform(
      config,
      accessGranted,
      securityConfig.clients,
      securityConfig.authorizers,
      securityConfig.matchers,
      params
    )

  private def loadSession(context: RequestContext): Unit =
    context.request.cookies
      .find(_.name == sessionCookieConfig.cookieName)
      .flatMap(cookie => securityConfig.sessionStore.load(cookie.value))
      .foreach { session =>
        session.touch()
        SessionHolder.set(session)
      }

  private def saveSession(res: Response[?]): Response[?] =
    (SessionHolder.get.flatMap(LazySession.resolve), securityConfig.sessionStore) match
      case (None, _) | (_, _: NoOpSessionStore) => res
      case (Some(session), store) =>
        store.save(session)
        res.settingCookie(
          Cookie(
            name = sessionCookieConfig.cookieName,
            value = session.id,
            path = Some(sessionCookieConfig.cookiePath),
            maxAge = sessionCookieConfig.maxAge.map(_.getSeconds.toInt),
            secure = sessionCookieConfig.secure,
            httpOnly = sessionCookieConfig.httpOnly,
            sameSite = true,
            sameSiteMode = Some(sessionCookieConfig.sameSite)
          )
        )
