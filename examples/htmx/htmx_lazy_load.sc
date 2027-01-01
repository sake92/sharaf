//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// https://four.htmx.org/patterns/lazy-load/

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.IndexView)
  case GET -> Path("graph") =>
    Thread.sleep(1000) // simulate slow, stonks
    val graph = html""" <img src="/img/tokyo.png"> """
    Response.withBody(graph)

PotatehSharafServer(
  routes,
  host = "localhost",
  port = 8181,
  notFoundHandler = SharafHandler.classpathResources("public")
).start()

println("Server started at http://localhost:8181")

object views {
  def IndexView =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
        <style>
        img {
            transition: opacity 300ms ease-in;
            width: 400px;
        }
        @starting-style {
            img {
                opacity: 0;
            }
        }
        </style>
    </head>
    <body>
        <div hx-get="/graph" hx-trigger="load">
            <img src="/img/bars.svg" alt="Result loading..." class="htmx-indicator">
        </div>
    </body>
    </html>
    """
}
