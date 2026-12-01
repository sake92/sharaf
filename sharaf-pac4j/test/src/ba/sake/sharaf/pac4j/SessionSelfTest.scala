package ba.sake.sharaf.pac4j

import scala.compiletime.uninitialized
import org.pac4j.testkit.SessionScenarios
import ba.sake.sharaf.undertow.UndertowSharafServer

class SessionSelfTest extends munit.FunSuite:

  var server: UndertowSharafServer = uninitialized
  def serverUrl = s"http://localhost:${server.port}"

  override def beforeAll(): Unit = server = FormLoginServer.start()

  override def afterAll(): Unit = server.stop()

  test("session isolation") { SessionScenarios.runSessionIsolation(serverUrl) }
  test("session fixation") { SessionScenarios.runSessionFixation(serverUrl) }
  test("session cookie flags") { SessionScenarios.runSessionCookieFlags(serverUrl) }
  test("concurrent sessions see own profile") { SessionScenarios.runConcurrentSessionsSeeOwnProfile(serverUrl) }
