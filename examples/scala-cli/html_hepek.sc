//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.25.0
//> using dep ba.sake::hepek-components:0.34.0

import java.io.OutputStream
import scalatags.Text.all.*
import ba.sake.hepek.html.HtmlPage
import ba.sake.sharaf.{html as _, *}
import ba.sake.sharaf.potateh.PotatehSharafServer

given ResponseWritable[HtmlPage] with
  def write(value: HtmlPage, outputStream: OutputStream): Unit =
    ResponseWritable[String].write("<!DOCTYPE html>" + value.contents, outputStream)
  def headers(value: HtmlPage): Seq[(HttpString, Seq[String])] =
    Seq(HttpString("Content-Type") -> Seq("text/html; charset=utf-8"))

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)
  case GET -> Path("hello", name) =>
    Response.withBody(HelloView(name))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

object IndexView extends HtmlPage:
  override def pageContent = div(
    p("Welcome!"),
    a(href := "/hello/Bob")("Hello world")
  )

class HelloView(name: String) extends HtmlPage:
  override def pageContent =
    div("Hello ", b(name), "!")
