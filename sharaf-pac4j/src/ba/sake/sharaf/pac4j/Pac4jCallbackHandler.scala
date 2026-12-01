package ba.sake.sharaf.pac4j

import ba.sake.sharaf.{RequestContext, Response, SharafHandler}

/** Handles the OAuth/OIDC callback endpoint. [[Pac4jSecurityHandler]] uses it for its `callbackPath`. */
final class Pac4jCallbackHandler(securityConfig: Pac4jSecurityConfig) extends SharafHandler:

  override def handle(context: RequestContext): Response[?] =
    val params = SharafFrameworkParameters(context)
    params.webContext.toResponse(perform(params), Response.redirect("/"))

  private[pac4j] def perform(params: SharafFrameworkParameters): AnyRef =
    val config = securityConfig.pac4jConfig
    config.getCallbackLogic.perform(
      config,
      "/", // defaultUrl, when no originally requested URL was saved
      true, // renewSession
      null, // defaultClient
      params
    )
