package fullstack

import sttp.model.StatusCode
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.undertow.UndertowSharafServer
import fullstack.views.*

@main def main: Unit =
  val module = FullstackModule(8181)
  module.server.start()
  println(s"Started HTTP server at ${module.baseUrl}")

class FullstackModule(port: Int) {

  def baseUrl = s"http://localhost:${server.port}"

  private val routes = Routes:
    case GET -> Path() =>
      Response.withBody(ShowFormPage(FormState.empty))

    case POST -> Path("form-submit") =>
      // invalid input does not throw: the form keeps what the user typed, plus the errors of each field
      val form = Request.current.bodyFormState[CreateCustomerForm]
      form.value match
        case Some(formData) =>
          Response.withBody(SucessPage(formData))
        case None =>
          Response.withBody(ShowFormPage(form)).withStatus(StatusCode.UnprocessableEntity)

    case GET -> Path("sse-events") =>
      val sseSender = SseSender()
        .onComplete(() => println("SSE stream completed"))
        .onError(e => println(s"SSE error (client disconnected?): ${e.getMessage}"))
      new Thread(() => {
        for i <- 1 to 5 do
          sseSender.send(
            ServerSentEvent.Message(
              data = html"""<div class="fade-me-in">event${i}</div>""".toString
            )
          )
          Thread.sleep(1_000)
        sseSender.send(ServerSentEvent.Done())
      }).start()
      Response.withBody(sseSender)

  val server = UndertowSharafServer(routes, "localhost", port)
}
