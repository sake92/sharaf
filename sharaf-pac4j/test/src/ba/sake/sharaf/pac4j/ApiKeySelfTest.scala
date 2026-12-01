package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import org.pac4j.testkit.ApiKeyScenarios
import org.pac4j.testkit.TestConfigs
import ba.sake.sharaf.*
import ba.sake.sharaf.undertow.UndertowSharafServer

class ApiKeySelfTest extends munit.FunSuite:

  var server: Option[UndertowSharafServer] = None
  var serverUrl: String = uninitialized

  override def beforeAll(): Unit =
    this.getClass.getClassLoader.setDefaultAssertionStatus(true)


    val pac4jConfig = TestConfigs.directConfig()

    val securityConfig = Pac4jSecurityConfig(
      pac4jConfig,
      clients = "ApiKeyClient",
    )

    val routes = Routes {
      case GET -> Path("protected") =>
        Response.withBody("OK")
    }

    val handler = Pac4jSecurityHandler(securityConfig, SharafHandler.routes(routes))
    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    serverUrl = s"http://localhost:${s.port}"
    server = Some(s)

  override def afterAll(): Unit =
    server.foreach(_.stop())

  test("happy path") { ApiKeyScenarios.runHappyPath(serverUrl) }
  test("missing key") { ApiKeyScenarios.runMissingKey(serverUrl) }
