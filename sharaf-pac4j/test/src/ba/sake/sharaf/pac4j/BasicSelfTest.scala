package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import org.pac4j.testkit.{BasicAuthScenarios, TestConfigs}
import ba.sake.sharaf.*
import ba.sake.sharaf.undertow.UndertowSharafServer

class BasicSelfTest extends munit.FunSuite:

  var server: Option[UndertowSharafServer] = None
  var serverUrl: String = uninitialized

  override def beforeAll(): Unit =
    this.getClass.getClassLoader.setDefaultAssertionStatus(true)


    val pac4jConfig = TestConfigs.basicAuthConfig()

    val securityConfig = Pac4jSecurityConfig(
      pac4jConfig,
      clients = "DirectBasicAuthClient",
    )

    val routes = Routes {
      case GET -> Path("protected")          => Response.withBody("OK")
      case GET -> Path("protected", "admin") => Response.withBody("ADMIN OK")
    }

    val handler = Pac4jSecurityHandler(securityConfig, SharafHandler.routes(routes))
    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    serverUrl = s"http://localhost:${s.port}"
    server = Some(s)

  override def afterAll(): Unit =
    server.foreach(_.stop())

  test("happy path") { BasicAuthScenarios.runHappyPath(serverUrl) }
  test("bad credentials") { BasicAuthScenarios.runBadCredentials(serverUrl) }
  test("missing auth") { BasicAuthScenarios.runMissingAuth(serverUrl) }
