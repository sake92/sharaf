//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.24.0

// https://htmx.org/examples/dialogs/

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.sharaf.htmx.*

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.IndexView)
  case POST -> Path("submit") =>
    val submittedData = Request.current.headers(RequestHeaders.Prompt).head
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
        <script src="https://unpkg.com/htmx.org@2.0.4"></script>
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
