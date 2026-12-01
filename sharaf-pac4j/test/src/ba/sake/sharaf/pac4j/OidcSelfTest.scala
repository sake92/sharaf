package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.pac4j.testkit.OidcScenarios
import org.pac4j.testkit.TestConfigs
import ba.sake.sharaf.*
import ba.sake.sharaf.undertow.UndertowSharafServer

class OidcSelfTest extends munit.FunSuite:

  var mockOAuthServer: Option[MockOAuth2Server] = None
  var sharafServer: Option[UndertowSharafServer] = None
  var serverUrl: String = uninitialized

  override def beforeAll(): Unit =
    this.getClass.getClassLoader.setDefaultAssertionStatus(true)

    val mockServer = new MockOAuth2Server()
    mockServer.start()
    mockOAuthServer = Some(mockServer)
    val mockServerUrl = mockServer.baseUrl().toString


    val pac4jConfig = TestConfigs.oidcConfig(mockServerUrl)

    val secConfig = Pac4jSecurityConfig(
      pac4jConfig,
      clients = "OidcClient",
      callbackPath = Some("/callback"),
      logoutPath = Some("/logout"),
      defaultLogoutUrl = "/",
      centralLogout = true,
      secureSessionCookie = false, // tests run over plain http
    )

    val handler = Pac4jSecurityHandler(secConfig, SharafHandler.routes(Routes {
      case GET -> Path("protected") => profileIdResponse
    }))

    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    serverUrl = s"http://localhost:${s.port}"
    sharafServer = Some(s)

  override def afterAll(): Unit =
    sharafServer.foreach(_.stop())
    mockOAuthServer.foreach(_.shutdown())

  test("unauthenticated redirect") {
    OidcScenarios.runUnauthenticatedRedirect(serverUrl, mockOAuthServer.get.baseUrl().toString)
  }

  test("callback error") {
    OidcScenarios.runCallbackError(serverUrl)
  }

  test("rp-initiated logout") {
    OidcScenarios.runRpInitiatedLogout(serverUrl, mockOAuthServer.get)
  }

  test("authorization code flow") {
    OidcScenarios.runAuthorizationCodeFlow(serverUrl, mockOAuthServer.get)
  }

  test("authorization code flow keeps query string") {
    OidcScenarios.runAuthorizationCodeFlowKeepsQueryString(serverUrl, mockOAuthServer.get)
  }

  test("redirect uri behind proxy") {
    OidcScenarios.runRedirectUriBehindProxy(serverUrl, mockOAuthServer.get.baseUrl().toString)
  }
