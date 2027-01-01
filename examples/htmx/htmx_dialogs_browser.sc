//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// https://four.htmx.org/patterns/dialogs/

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.sharaf.htmx.*

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.IndexView)
  case POST -> Path("submit") =>
    // hx-prompt sends the answer URI-encoded, where "+" is a literal plus
    val prompt = Request.current.headers(RequestHeaders.Prompt).head
    val submittedData = URLDecoder.decode(prompt.replace("+", "%2B"), StandardCharsets.UTF_8)
    Response.withBody(
      html"""
        <div>
          <p>You submitted: $submittedData</p>
        </div>
      """
    )

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

object views {
  def IndexView =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
        <script src="https://unpkg.com/htmx.org@4.0.2/dist/ext/hx-prompt.min.js"></script>
    </head>
    <body>
        <div>
            <button hx-post="/submit"
                  hx-prompt="Enter a string"
                  hx-confirm="Are you sure?"
                  hx-target="#response">
                Prompt Submission
            </button>
            <div id="response"></div>
        </div>
    </body>
    </html>
    """

}
