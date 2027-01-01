package ba.sake.sharaf.potateh

import sttp.client4.*
import sttp.client4.ws.sync.*
import ba.sake.sharaf.{Response as SharafResponse, *}

/** A complete WebSocket client, next to the raw one of [[handlers.AbstractWebSocketTest]]. */
class WebSocketClientTest extends munit.FunSuite with PotatehServerFixture {

  test("talks to the sttp client, also with a large message") {
    val routes = Routes { case GET -> Path("echo") =>
      SharafResponse.webSocket { ws =>
        ws.foreach {
          case WebSocketMessage.Text(text)    => ws.send(text)
          case WebSocketMessage.Binary(bytes) => ws.send(bytes)
        }
      }
    }
    val large = "ž" * 100_000
    withDefaultRoutes(routes) { url =>
      val received = basicRequest
        .get(uri"${url.replace("http://", "ws://")}/echo")
        .response(asWebSocketAlways { ws =>
          ws.sendText("small")
          val small = ws.receiveText()
          ws.sendText(large)
          (small = small, large = ws.receiveText())
        })
        .send(DefaultSyncBackend())
        .body
      assertEquals(received.small, "small")
      assertEquals(received.large, large)
    }
  }
}
