package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import no.nav.security.mock.oauth2.MockOAuth2Server
import org.pac4j.oidc.client.OidcClient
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
    val oidcClient = pac4jConfig.getClients.findClient("OidcClient").get.asInstanceOf[OidcClient]

    val secConfig = Pac4jSecurityConfig(
      pac4jConfig,
      clients = "OidcClient",
      callbackPath = Some("/callback"),
      logoutPath = Some("/logout"),
      defaultLogoutUrl = "/",
    )

    val handler = SharafHandler.sessions(
      Pac4jSecurityHandler(secConfig, SharafHandler.routes(Routes {
        case GET -> Path("protected") => Response.withBody("OK")
      }))
    )

    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    serverUrl = s"http://localhost:${s.port}"
    oidcClient.setCallbackUrl(s"$serverUrl/callback")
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

  // TODO(pac4j-testkit): OidcScenarios builds DefaultOAuth2TokenCallback(issuer, subject, "test-client-id", audience, ...)
  // against the old mock-oauth2-server signature. Since 5.x the 3rd parameter is typeHeader, so ID tokens get
  // typ=test-client-id and nimbus rejects them. It should pass "JWT" there. Not fixable here: enqueueCallback is final.
  test("logout".ignore) {
    OidcScenarios.runLogout(serverUrl, mockOAuthServer.get)
  }

  // TODO(pac4j-testkit): same JWT typ issue as above.
  test("authorization code flow".ignore) {
    OidcScenarios.runAuthorizationCodeFlow(serverUrl, mockOAuthServer.get)
  }
