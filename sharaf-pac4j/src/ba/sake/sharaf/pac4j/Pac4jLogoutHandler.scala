package ba.sake.sharaf.pac4j

import sttp.model.StatusCode
import ba.sake.sharaf.{HttpMethod, RequestContext, Response, SharafHandler}

/** Handles the logout endpoint: local logout, plus logout at the identity provider when `centralLogout` is set.
  * Only POST logs out, since logout changes state. [[Pac4jSecurityHandler]] uses it for its `logoutPath`.
  */
final class Pac4jLogoutHandler(securityConfig: Pac4jSecurityConfig) extends SharafHandler:

  override def handle(context: RequestContext): Response[?] =
    if context.params.method != HttpMethod.POST then
      Response.withStatus(StatusCode.MethodNotAllowed).settingHeader("Allow", "POST")
    else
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
      securityConfig.centralLogout,
      params
    )
