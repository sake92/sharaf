package ba.sake.sharaf.handlers

import ba.sake.querson.QueryStringMap
import ba.sake.sharaf.*
import ba.sake.sharaf.routing.Path

class SecurityHeadersHandlerTest extends munit.FunSuite {

  private object TestRequest extends Request {
    def headers: Map[HttpString, Seq[String]] = Map.empty
    def rawPath: String = "/"
    def queryParamsRaw: QueryStringMap = Map.empty
  }

  /** The effective response headers when `app` is wrapped with `settings`. */
  private def respond(
      settings: SecurityHeadersSettings = SecurityHeadersSettings.default,
      app: SharafHandler = _ => Response.withBody("body")
  ): Map[String, Seq[String]] = {
    val response = SharafHandler
      .securityHeaders(app, settings)
      .handle(RequestContext((method = HttpMethod.GET, path = Path("x")), TestRequest))
    val bodyHeaders = response.body.toSeq.flatMap(response.rw.headers)
    response.headerUpdates
      .resolve(bodyHeaders)
      .collect { case HeaderUpdate.Set(name, values) => name.toString -> values }
      .toMap
  }

  test("default headers are added") {
    val headers = respond()
    assertEquals(
      headers.get("Content-Security-Policy"),
      Some(Seq("default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'"))
    )
    assertEquals(headers.get("Strict-Transport-Security"), Some(Seq("max-age=31536000")))
    assertEquals(headers.get("X-Content-Type-Options"), Some(Seq("nosniff")))
    assertEquals(headers.get("X-Frame-Options"), Some(Seq("DENY")))
    assertEquals(headers.get("Referrer-Policy"), Some(Seq("strict-origin-when-cross-origin")))
    assertEquals(headers.get("Cross-Origin-Opener-Policy"), Some(Seq("same-origin")))
    assertEquals(headers.get("Permissions-Policy"), None)
  }

  test("a header the response sets is kept") {
    val headers = respond(app =
      _ => Response.withBody("body").settingHeader("content-security-policy", "default-src 'none'")
    )
    assertEquals(headers.get("content-security-policy"), Some(Seq("default-src 'none'")))
    assertEquals(headers.get("X-Frame-Options"), Some(Seq("DENY")))
  }

  test("a header the response removes stays removed") {
    val removedBySet = respond(app = _ => Response.withBody("body").settingHeader("X-Frame-Options", Seq.empty))
    assertEquals(removedBySet.get("X-Frame-Options"), None)
    val removed = respond(app = _ => Response.withBody("body").removingHeader("Referrer-Policy"))
    assertEquals(removed.get("Referrer-Policy"), None)
    assertEquals(removed.get("X-Content-Type-Options"), Some(Seq("nosniff")))
  }

  test("settings can change, add and remove headers") {
    val settings = SecurityHeadersSettings.default
      .withStrictTransportSecurity(Some("max-age=63072000; includeSubDomains"))
      .withPermissionsPolicy(Some("camera=(), microphone=()"))
      .withFrameOptions(None)
    val headers = respond(settings)
    assertEquals(headers.get("Strict-Transport-Security"), Some(Seq("max-age=63072000; includeSubDomains")))
    assertEquals(headers.get("Permissions-Policy"), Some(Seq("camera=(), microphone=()")))
    assertEquals(headers.get("X-Frame-Options"), None)
    assertEquals(headers.get("X-Content-Type-Options"), Some(Seq("nosniff")))
  }

  test("headers are added to error responses too") {
    val headers = respond(app = _ => Response.withStatus(sttp.model.StatusCode.NotFound).withBody("Not Found"))
    assertEquals(headers.get("X-Content-Type-Options"), Some(Seq("nosniff")))
  }
}
