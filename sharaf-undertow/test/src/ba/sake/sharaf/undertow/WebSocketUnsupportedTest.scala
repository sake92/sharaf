package ba.sake.sharaf.undertow

import sttp.client4.quick.*
import ba.sake.sharaf.{Response as SharafResponse, *}

class WebSocketUnsupportedTest extends munit.FunSuite with UndertowServerFixture {

  test("a WebSocket route fails instead of pretending to upgrade") {
    val routes = Routes { case GET -> Path("ws") => SharafResponse.webSocket(_ => ()) }
    withDefaultRoutes(routes) { url =>
      assertEquals(quickRequest.get(uri"$url/ws").send().code.code, 500)
    }
  }
}
