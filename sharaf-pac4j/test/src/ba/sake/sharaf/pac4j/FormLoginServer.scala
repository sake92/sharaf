package ba.sake.sharaf.pac4j

import org.pac4j.core.context.CallContext
import org.pac4j.core.credentials.UsernamePasswordCredentials
import org.pac4j.core.engine.savedrequest.DefaultSavedRequestHandler
import org.pac4j.core.exception.http.WithLocationAction
import org.pac4j.core.profile.ProfileManager
import org.pac4j.http.client.indirect.FormClient
import org.pac4j.testkit.TestConfigs
import sttp.model.StatusCode
import ba.sake.formson.FormValue
import ba.sake.sharaf.*
import ba.sake.sharaf.session.{InMemorySessionStore, SessionConfig}
import ba.sake.sharaf.undertow.UndertowSharafServer

/** Form-login app for the pac4j-testkit form and session scenarios:
  *   - `GET /login` shows the form, `POST /login` logs in
  *   - `/protected` needs a login, `/protected/admin` also needs `ROLE_ADMIN`
  *   - `POST /logout` logs out
  */
object FormLoginServer:

  def start(): UndertowSharafServer =
    val sessionStore = InMemorySessionStore()
    val pac4jConfig = TestConfigs.formConfig()
    val formClient = pac4jConfig.getClients.findClient("FormClient").get.asInstanceOf[FormClient]

    val userHandler = Pac4jSecurityHandler(
      Pac4jSecurityConfig(
        pac4jConfig,
        clients = "FormClient",
        logoutPath = Some("/logout"),
        sessionStore = sessionStore,
        secureSessionCookie = false // tests run over plain http
      ),
      SharafHandler.routes(Routes { case GET -> Path("protected") => Response.withBody("OK") })
    )
    val adminHandler = Pac4jSecurityHandler(
      Pac4jSecurityConfig(
        pac4jConfig,
        clients = "FormClient",
        authorizers = "admin",
        sessionStore = sessionStore,
        secureSessionCookie = false
      ),
      SharafHandler.routes(Routes { case GET -> Path("protected", "admin") => Response.withBody("ADMIN OK") })
    )

    val handler: SharafHandler = ctx =>
      ctx.params match
        case (HttpMethod.POST, Path("login"))         => login(ctx, formClient, sessionStore)
        case (_, Path("login"))                       => Response.withBody(LoginForm)
        case (_, Path("protected", "admin"))          => adminHandler.handle(ctx)
        case _                                        => userHandler.handle(ctx)

    val sessions = SharafHandler.sessions(handler, Some(sessionStore), SessionConfig.default.withSecure(false))
    val server = UndertowSharafServer(sessions, "localhost", 0, None)
    server.start()
    server

  private val LoginForm =
    """<form action="/login" method="post"><input name="username"/><input name="password"/></form>"""

  /** Authenticates, renews the session (against session fixation), then goes back to the originally requested URL. */
  private def login(
      ctx: RequestContext,
      formClient: FormClient,
      sessionStore: ba.sake.sharaf.session.SessionStore
  ): Response[?] =
    def field(name: String) =
      ctx.request.bodyFormRaw.getOrElse(name, Seq.empty).collectFirst { case FormValue.Str(s) => s }.getOrElse("")
    val webContext = SharafFrameworkParameters(ctx).webContext
    val pac4jSessionStore = SharafSessionStore(sessionStore)
    val callContext = CallContext(webContext, pac4jSessionStore)
    val credentials = UsernamePasswordCredentials(field("username"), field("password"))

    val authenticated = formClient.getAuthenticator.validate(callContext, credentials)
    if authenticated.isEmpty then Response.redirect("/login?error").withStatus(StatusCode.Found)
    else
      ProfileManager(webContext, pac4jSessionStore).save(true, authenticated.get.getUserProfile, false)
      val redirectTo = DefaultSavedRequestHandler().restore(callContext, "/protected") match
        case action: WithLocationAction => action.getLocation
        case _                          => "/protected"
      pac4jSessionStore.renewSession(webContext)
      Response.redirect(redirectTo).withStatus(StatusCode.Found)
