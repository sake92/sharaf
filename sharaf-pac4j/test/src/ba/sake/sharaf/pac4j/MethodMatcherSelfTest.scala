package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import org.pac4j.jwt.credentials.authenticator.JwtAuthenticator
import org.pac4j.testkit.AuthorizerScenarios
import org.pac4j.testkit.TestConfigs
import ba.sake.sharaf.*
import ba.sake.sharaf.undertow.UndertowSharafServer

class MethodMatcherSelfTest extends munit.FunSuite:

  var server: Option[UndertowSharafServer] = None
  var serverUrl: String = uninitialized

  override def beforeAll(): Unit =
    this.getClass.getClassLoader.setDefaultAssertionStatus(true)


    val pac4jConfig = TestConfigs.methodMatcherConfig()
    // Fix for pac4j 6.5.2: extract "roles" claim into profile roles
    val headerClient = pac4jConfig.getClients.findClient("HeaderClient").get
      .asInstanceOf[org.pac4j.http.client.direct.HeaderClient]
    val jwtAuth = headerClient.getAuthenticator.asInstanceOf[JwtAuthenticator]
    jwtAuth.setProfileDefinition(new RoleExtractingJwtProfileDefinition)

    // /protected: security only runs for GET (HttpMethodMatcher), so POST skips it
    val securityConfig = Pac4jSecurityConfig(
      pac4jConfig,
      clients = "HeaderClient",
      matchers = "getOnly",
    )
    val routes = Routes {
      case GET -> Path("protected")  => Response.withBody("OK")
      case POST -> Path("protected") => Response.withBody("OK")
    }
    val handler = Pac4jSecurityHandler(securityConfig, SharafHandler.routes(routes))

    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    serverUrl = s"http://localhost:${s.port}"
    server = Some(s)

  override def afterAll(): Unit =
    server.foreach(_.stop())

  test("method matcher get allowed") { AuthorizerScenarios.runMethodMatcherGetAllowed(serverUrl) }

  test("method matcher get requires auth") { AuthorizerScenarios.runMethodMatcherGetRequiresAuth(serverUrl) }
  test("method matcher post skips security") { AuthorizerScenarios.runMethodMatcherPostSkipsSecurity(serverUrl) }
