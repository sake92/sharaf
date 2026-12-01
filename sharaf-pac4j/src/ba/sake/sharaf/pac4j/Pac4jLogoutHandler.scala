package ba.sake.sharaf.pac4j

import ba.sake.sharaf.{RequestContext, Response, SharafHandler}

/** Handles the logout endpoint (local logout). [[Pac4jSecurityHandler]] uses it for its `logoutPath`. */
final class Pac4jLogoutHandler(securityConfig: Pac4jSecurityConfig) extends SharafHandler:

  override def handle(context: RequestContext): Response[?] =
    val params = SharafFrameworkParameters(context)
    params.webContext.toResponse(perform(params), Response.redirect(securityConfig.defaultLogoutUrl))

  private[pac4j] def perform(params: SharafFrameworkParameters): AnyRef =
    val config = securityConfig.pac4jConfig
    config.getLogoutLogic.perform(
      config,
      securityConfig.defaultLogoutUrl,
      null, // logoutUrlPattern
      true, // localLogout
      true, // destroySession
      false, // centralLogout
      params
    )
