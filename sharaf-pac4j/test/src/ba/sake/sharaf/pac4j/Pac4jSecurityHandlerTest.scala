package ba.sake.sharaf.pac4j

import java.util.Optional
import sttp.model.*
import sttp.client4.quick.*
import org.pac4j.core.client.Clients
import org.pac4j.core.config.Config
import org.pac4j.core.context.{CallContext, HttpConstants as Pac4jHttpConstants}
import org.pac4j.core.credentials.{Credentials, TokenCredentials}
import org.pac4j.core.credentials.authenticator.Authenticator
import org.pac4j.core.matching.matcher.{DefaultMatchers, PathMatcher}
import org.pac4j.core.profile.CommonProfile
import org.pac4j.http.client.direct.HeaderClient
import ba.sake.sharaf.*
import ba.sake.sharaf.undertow.UndertowSharafServer

class Pac4jSecurityHandlerTest extends munit.FunSuite:

  def port: Int = server.get.port
  def baseUrl: String = s"http://localhost:${port}"

  val authHeader = "Authorization"
  val authClient = HeaderClient(authHeader, TestHeaderAuthenticator())
  authClient.setName("HeaderClient")
  authClient.setSaveProfileInSession(true)

  val clients = Clients(authClient)
  val pac4jConfig = Config(clients)

  val publicMatcherName = "publicRoutes"
  val publicMatcher = PathMatcher()
  publicMatcher.excludePaths("/public")
  pac4jConfig.addMatcher(publicMatcherName, publicMatcher)

  val securityConfig = Pac4jSecurityConfig(
    pac4jConfig,
    clients = "HeaderClient",
    matchers = s"${DefaultMatchers.SECURITYHEADERS},$publicMatcherName",
  )

  val appRoutes = Routes {
    case GET -> Path("public")    => Response.withBody("public data")
    case GET -> Path("protected") => Response.withBody("secret data")
    case GET -> Path("protected", "not-allowed") =>
      throw exceptions.MethodNotAllowedException("nope")
  }

  val handler = SharafHandler.exceptions(
    Pac4jSecurityHandler(
      securityConfig,
      SharafHandler.routes(appRoutes)
    )
  )
  var server: Option[UndertowSharafServer] = None

  override def beforeAll(): Unit =
    val s = UndertowSharafServer(handler, "localhost", 0, None)
    s.start()
    server = Some(s)

  override def afterAll(): Unit =
    server.foreach(_.stop())

  test("public route is accessible without authentication"):
    val res = quickRequest.get(uri"${baseUrl}/public").send()
    assertEquals(res.code, StatusCode.Ok)
    assertEquals(res.body, "public data")

  test("protected route returns 401 without authentication"):
    val res = quickRequest.get(uri"${baseUrl}/protected").send()
    assertEquals(res.code.code, Pac4jHttpConstants.UNAUTHORIZED)

  test("protected route returns 200 with valid auth header"):
    val res = quickRequest.get(uri"${baseUrl}/protected")
      .header(authHeader, "user123")
      .send()
    assertEquals(res.code, StatusCode.Ok)
    assertEquals(res.body, "secret data")

  test("authenticated response uses the shared session cookie"):
    val res = quickRequest.get(uri"${baseUrl}/protected")
      .header(authHeader, "user123")
      .send()
    val setCookies = res.headers.filter(_.name.equalsIgnoreCase("Set-Cookie")).map(_.value)
    val sessionCookie = setCookies
      .find(_.startsWith("SESSION="))
      .getOrElse(fail(s"Expected a SESSION cookie, got: $setCookies"))
    assert(sessionCookie.contains("Path=/"), sessionCookie)
    assert(sessionCookie.contains("Secure"), sessionCookie)
    assert(sessionCookie.contains("HttpOnly"), sessionCookie)
    assert(sessionCookie.contains("SameSite=Lax"), sessionCookie)

  test("Sharaf exceptions thrown behind the security handler keep their status"):
    val notAllowed = quickRequest.get(uri"${baseUrl}/protected/not-allowed").header(authHeader, "user123").send()
    assertEquals(notAllowed.code, StatusCode.MethodNotAllowed)
    val notFound = quickRequest.get(uri"${baseUrl}/protected/missing").header(authHeader, "user123").send()
    assertEquals(notFound.code, StatusCode.NotFound)

  // --- Security headers tests ---

  test("security headers present on success response (authenticated)"):
    val res = quickRequest.get(uri"${baseUrl}/protected")
      .header(authHeader, "user123")
      .send()
    assertEquals(res.code, StatusCode.Ok)

    // These headers are always set by DefaultMatchers.SECURITYHEADERS
    assertEquals(res.header("X-Content-Type-Options"), Some("nosniff"))
    assertEquals(res.header("X-Frame-Options"), Some("DENY"))
    assertEquals(res.header("X-XSS-Protection"), Some("1; mode=block"))

    // Cache control headers (not suppressed for this URL)
    assert(res.header("Cache-Control").isDefined)
    assert(res.header("Cache-Control").get.contains("no-cache"))
    assertEquals(res.header("Pragma"), Some("no-cache"))
    assertEquals(res.header("Expires"), Some("0"))

  test("security headers present on failure response (401)"):
    val res = quickRequest.get(uri"${baseUrl}/protected").send()
    assertEquals(res.code.code, Pac4jHttpConstants.UNAUTHORIZED)

    assertEquals(res.header("X-Content-Type-Options"), Some("nosniff"))
    assertEquals(res.header("X-Frame-Options"), Some("DENY"))
    assertEquals(res.header("X-XSS-Protection"), Some("1; mode=block"))

    assert(res.header("Cache-Control").isDefined)
    assertEquals(res.header("Pragma"), Some("no-cache"))
    assertEquals(res.header("Expires"), Some("0"))

class TestHeaderAuthenticator extends Authenticator:

  override def validate(ctx: CallContext, credentials: Credentials): Optional[Credentials] =
    credentials match
      case tc: TokenCredentials =>
        val token = tc.getToken
        if token != null && token.nonEmpty then
          val profile = new CommonProfile()
          profile.setId(token)
          profile.addAttribute("username", token)
          tc.setUserProfile(profile)
          Optional.of(tc)
        else Optional.empty()
      case _ => Optional.empty()
