//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.formson.FormDataRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

case class LoginForm(username: String) derives FormDataRW

val routes = Routes:
  case GET -> Path() =>
    val visits = Session.current.getOpt[Int]("visits").getOrElse(0) + 1
    Session.current.set("visits", visits)
    Response.withBody(HomeView(Session.current.getOpt[String]("username"), visits))

  case POST -> Path("login") =>
    val form = Request.current.bodyForm[LoginForm]
    // check the password here
    Session.current.regenerate()
    Session.current.set("username", form.username)
    Response.redirect("/")

  case POST -> Path("logout") =>
    Session.current.invalidate()
    Response.redirect("/")

// cookies are HTTPS-only by default; turn that off only for local development
val sessionConfig = SessionConfig.default.withSecure(false)

val handler = SharafHandler.sessions(
  SharafHandler.exceptions(SharafHandler.csrf(SharafHandler.routes(routes))),
  config = sessionConfig
)

PotatehSharafServer(handler, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

def HomeView(username: Option[String], visits: Int) =
  val csrfField = html"""<input type="hidden" name="_csrf" value="${Csrf.token}">"""
  val form = username match
    case Some(name) =>
      html"""<form action="/logout" method="POST">${csrfField} Hello ${name}! <button>Log out</button></form>"""
    case None =>
      html"""<form action="/login" method="POST">${csrfField} <input name="username"> <button>Log in</button></form>"""
  html"""
    <!DOCTYPE html>
    <html>
    <body>
      <p>Visits: ${visits}</p>
      ${form}
    </body>
    </html>
  """
