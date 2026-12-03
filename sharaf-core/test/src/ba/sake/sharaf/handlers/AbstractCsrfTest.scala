package ba.sake.sharaf.handlers

import sttp.client4.quick.*
import sttp.model.StatusCode
import ba.sake.sharaf.*

abstract class AbstractCsrfTest extends munit.FunSuite with ServerFixture {

  private val routes = Routes {
    case GET -> Path("token")        => Response.withBody(Csrf.token)
    case POST -> Path("save")        => Response.withBody("saved")
    case POST -> Path("form-value")  => Response.withBody(Request.current.bodyFormRaw.keys.toSeq.sorted.mkString(","))
    case POST -> Path("api", "save") => Response.withBody("api saved")
    case POST -> Path("login") =>
      Session.current.regenerate()
      Response.withBody(Csrf.token)
  }

  private def handler = SharafHandler.sessions(
    SharafHandler.exceptions(
      SharafHandler.csrf(SharafHandler.routes(routes), exempt = _.params.path.segments.headOption.contains("api"))
    ),
    config = SessionConfig.default.withSecure(false)
  )

  /** Keeps the session cookie between requests, like a browser. */
  private final class Browser(base: String) {
    private var cookie = Option.empty[String]
    def send(req: sttp.client4.Request[String]) = {
      val response = cookie.fold(req)(req.header("Cookie", _)).send(httpBackend)
      response.header("Set-Cookie").foreach(c => cookie = Some(c.split(";", 2).head))
      response
    }
    def token(): String = send(request.get(uri"$base/token")).body
    def postForm(path: String, fields: (String, String)*) = send(request.post(uri"$base/$path").body(fields.toMap))
  }

  private def withBrowser(check: (String, Browser) => Unit): Unit =
    withHandler(handler)(base => check(base, Browser(base)))

  test("GET requests are not checked") {
    withBrowser { (base, browser) =>
      assertEquals(browser.send(request.get(uri"$base/token")).code, StatusCode.Ok)
    }
  }

  test("a form with the token is accepted, and the route can still read the form") {
    withBrowser { (_, browser) =>
      val token = browser.token()
      assertEquals(browser.postForm("save", "_csrf" -> token, "name" -> "Bob").body, "saved")
      assertEquals(browser.postForm("form-value", "_csrf" -> token, "name" -> "Bob").body, "_csrf,name")
    }
  }

  test("a multipart form with the token is accepted") {
    withBrowser { (base, browser) =>
      val token = browser.token()
      val response = browser.send(request.post(uri"$base/save").multipartBody(multipart("_csrf", token)))
      assertEquals(response.body, "saved")
    }
  }

  test("the X-CSRF-Token header is accepted, e.g. from htmx") {
    withBrowser { (base, browser) =>
      val token = browser.token()
      val response = browser.send(request.post(uri"$base/save").header("X-CSRF-Token", token).body("{}"))
      assertEquals(response.body, "saved")
    }
  }

  test("a missing or wrong token is rejected with 403") {
    withBrowser { (base, browser) =>
      val token = browser.token()
      assertEquals(browser.postForm("save", "name" -> "Bob").code, StatusCode.Forbidden)
      assertEquals(browser.postForm("save", "_csrf" -> (token + "x")).code, StatusCode.Forbidden)
      assertEquals(browser.postForm("save", "_csrf" -> "").code, StatusCode.Forbidden)
      assertEquals(browser.send(request.delete(uri"$base/save")).code, StatusCode.Forbidden)
    }
  }

  test("another session's token is rejected") {
    withBrowser { (base, attacker) =>
      val attackersToken = attacker.token()
      val victim = Browser(base)
      victim.token()
      assertEquals(victim.postForm("save", "_csrf" -> attackersToken).code, StatusCode.Forbidden)
    }
  }

  test("regenerating the session (login) issues a new token") {
    withBrowser { (_, browser) =>
      val before = browser.token()
      val after = browser.postForm("login", "_csrf" -> before).body
      assertNotEquals(after, before)
      assertEquals(browser.postForm("save", "_csrf" -> before).code, StatusCode.Forbidden)
      assertEquals(browser.postForm("save", "_csrf" -> after).body, "saved")
    }
  }

  test("exempt requests are not checked") {
    withBrowser { (base, browser) =>
      assertEquals(browser.send(request.post(uri"$base/api/save").body("{}")).body, "api saved")
    }
  }
}
