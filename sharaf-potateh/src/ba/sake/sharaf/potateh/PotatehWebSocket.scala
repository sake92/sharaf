package ba.sake.sharaf.potateh

import ba.sake.potateh.{Headers, websocket as pws}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.WebSocketClosedException

private[potateh] final class PotatehWebSocket(underlying: pws.WebSocket) extends WebSocket {

  override def receive(): Option[WebSocketMessage] = underlying.receive().map {
    case text: pws.WebSocketMessage.Text     => WebSocketMessage.Text(text.value)
    case binary: pws.WebSocketMessage.Binary => WebSocketMessage.Binary(binary.value)
  }

  override def send(text: String): Unit = sending(underlying.send(text))

  override def send(bytes: Array[Byte]): Unit = sending(underlying.send(bytes))

  override def close(code: Int, reason: String): Unit = underlying.close(code, reason)

  override def abort(): Unit = underlying.abort()

  private inline def sending(inline send: Unit): Unit =
    try send
    catch { case e: pws.WebSocketClosedException => throw WebSocketClosedException(e) }
}

private[potateh] object PotatehWebSocket {

  /** The 101 response, or a 400 or 426 if the request is not a valid handshake, with the route's `headers`. */
  def upgrade(
      request: ba.sake.potateh.Request,
      upgrade: WebSocketUpgrade,
      headers: Headers
  ): ba.sake.potateh.Response = {
    val config = pws.WebSocketConfig.Default
      .withMaxMessageBytes(upgrade.settings.maxMessageBytes)
      .withPingInterval(upgrade.settings.pingInterval)
    val response = pws.WebSocket.upgrade(request, config) { ws =>
      try upgrade.handle(PotatehWebSocket(ws))
      // The client left while the handler was sending: a normal end, not a failure.
      catch { case _: WebSocketClosedException => () }
    }
    response.withHeaders(Headers.unchecked(headers.fields.appendedAll(response.headers.fields)))
  }
}
