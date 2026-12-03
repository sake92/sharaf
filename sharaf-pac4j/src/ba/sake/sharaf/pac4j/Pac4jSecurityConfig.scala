package ba.sake.sharaf.pac4j

import org.pac4j.core.config.Config
import org.pac4j.core.adapter.FrameworkAdapter
import ba.sake.sharaf.session.SessionStore

/** Wraps a pac4j [[Config]] with Sharaf adapters pre-wired.
  *
  * @param pac4jConfig
  *   The pac4j Config to wrap. Sharaf factories are applied on construction.
  * @param clients
  *   Comma-separated client names (e.g. "HeaderClient,OAuthClient")
  * @param authorizers
  *   Comma-separated authorizer names
  * @param matchers
  *   Comma-separated matcher names
  * @param callbackPath
  *   Optional OAuth callback path
  * @param logoutPath
  *   Optional logout path. Only POST requests log out, since logout changes state.
  * @param sessionStore
  *   Sharaf session store for non-stateless auth
  * @param secureSessionCookie
  *   Whether the session cookie requires HTTPS (default: true)
  * @param centralLogout
  *   Also log out at the identity provider (e.g. OIDC RP-initiated logout) (default: false)
  */
final class Pac4jSecurityConfig(
    val pac4jConfig: Config,
    val clients: String = "",
    val authorizers: String = "",
    val matchers: String = "",
    val callbackPath: Option[String] = None,
    val logoutPath: Option[String] = None,
    val defaultLogoutUrl: String = "/",
    val sessionStore: SessionStore = ba.sake.sharaf.session.InMemorySessionStore(),
    val secureSessionCookie: Boolean = true,
    val centralLogout: Boolean = false
):

  // Apply Sharaf adapters
  pac4jConfig.setWebContextFactory(SharafWebContext.factory)
  pac4jConfig.setSessionStoreFactory(SharafSessionStore.factory(sessionStore))
  pac4jConfig.setHttpActionAdapter(SharafHttpActionAdapter())
  FrameworkAdapter.INSTANCE.applyDefaultSettingsIfUndefined(pac4jConfig)

  def withSessionStore(store: SessionStore): Pac4jSecurityConfig = copy(sessionStore = store)

  def withCallbackPath(path: String): Pac4jSecurityConfig = copy(callbackPath = Some(path))

  def withLogoutPath(path: String): Pac4jSecurityConfig = copy(logoutPath = Some(path))

  def withDefaultLogoutUrl(url: String): Pac4jSecurityConfig = copy(defaultLogoutUrl = url)

  def withSecureSessionCookie(secure: Boolean): Pac4jSecurityConfig = copy(secureSessionCookie = secure)

  def withCentralLogout(central: Boolean): Pac4jSecurityConfig = copy(centralLogout = central)

  private def copy(
      callbackPath: Option[String] = callbackPath,
      logoutPath: Option[String] = logoutPath,
      defaultLogoutUrl: String = defaultLogoutUrl,
      sessionStore: SessionStore = sessionStore,
      secureSessionCookie: Boolean = secureSessionCookie,
      centralLogout: Boolean = centralLogout
  ): Pac4jSecurityConfig =
    new Pac4jSecurityConfig(
      pac4jConfig,
      clients,
      authorizers,
      matchers,
      callbackPath,
      logoutPath,
      defaultLogoutUrl,
      sessionStore,
      secureSessionCookie,
      centralLogout
    )
