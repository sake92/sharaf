package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import org.pac4j.testkit.FormScenarios
import ba.sake.sharaf.undertow.UndertowSharafServer

class FormSelfTest extends munit.FunSuite:

  var server: UndertowSharafServer = uninitialized
  def serverUrl = s"http://localhost:${server.port}"

  override def beforeAll(): Unit = server = FormLoginServer.start()

  override def afterAll(): Unit = server.stop()

  test("happy path") { FormScenarios.runHappyPath(serverUrl) }
  test("bad credentials") { FormScenarios.runBadCredentials(serverUrl) }
  test("redirect when unauthenticated") { FormScenarios.runRedirectWhenUnauthenticated(serverUrl) }
  test("redirect after login to requested url") { FormScenarios.runRedirectAfterLoginToRequestedUrl(serverUrl) }
  test("redirect after login keeps query string") { FormScenarios.runRedirectAfterLoginKeepsQueryString(serverUrl) }
  test("logout requires post") { FormScenarios.runLogoutRequiresPost(serverUrl) }
  test("logout with custom redirect") { FormScenarios.runLogoutWithCustomRedirect(serverUrl) }
