//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.formson.FormDataRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

// https://four.htmx.org/patterns/file-upload/

// htmx 4 uses fetch(), which has no upload progress events, so this shows an indicator
val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.IndexView)
  case POST -> Path("upload") =>
    case class FileUpload(file: java.nio.file.Path) derives FormDataRW
    val fileUpload = Request.current.bodyForm[FileUpload]
    Thread.sleep(500) // simulate slow backend :)
    Response.withBody(html"<div>Upload done!</div>")

PotatehSharafServer(
  routes,
  host = "localhost",
  port = 8181,
  notFoundHandler = SharafHandler.classpathResources("public")
).start()

println(s"Server started at http://localhost:8181")

object views {

  def IndexView = createPage(
    html"""
    <form hx-post="/upload" hx-encoding="multipart/form-data" hx-disable="find button">
        <input type="file" name="file" />
        <button type="submit">Upload</button>
        <img src="/img/bars.svg" class="htmx-indicator" alt="Uploading...">
    </form>
    """
  )

  private def createPage(bodyContent: Html) =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
    </head>
    <body>
    ${bodyContent}
    </body>
    </html>
    """

}
