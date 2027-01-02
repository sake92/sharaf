package ba.sake.sharaf.undertow

import java.util.Base64
import java.util.concurrent.{ConcurrentHashMap, TimeUnit}
import scala.jdk.CollectionConverters.*
import scala.util.Try
import io.undertow.server.HttpServerExchange
import io.undertow.util.{Headers, HttpString as UndertowHttpString, Methods, Protocols, StatusCodes}
import io.undertow.websockets.{WebSocketConnectionCallback, WebSocketProtocolHandshakeHandler}
import ba.sake.sharaf.*

/** The open WebSockets of one handler. */
private[undertow] final class UndertowWebSockets {
  private val open = ConcurrentHashMap.newKeySet[UndertowWebSocket]()
  @volatile private var stopping = false

  /** Answers a handshake with the 101, or with a 400 or 426 if it is not valid. Response headers are already set. */
  def upgrade(exchange: HttpServerExchange, upgrade: WebSocketUpgrade): Unit =
    refusal(exchange) match {
      case Some(status) =>
        if status == StatusCodes.UPGRADE_REQUIRED then {
          exchange.getResponseHeaders.put(Headers.UPGRADE, "websocket")
          exchange.getResponseHeaders.put(Headers.CONNECTION, "Upgrade")
          exchange.getResponseHeaders.put(Headers.SEC_WEB_SOCKET_VERSION, "13")
        }
        exchange.setStatusCode(status)
      case None =>
        val onConnect: WebSocketConnectionCallback = (_, channel) => {
          val webSocket = UndertowWebSocket(channel, upgrade.settings)
          open.add(webSocket)
          webSocket.start(upgrade.handle, () => open.remove(webSocket))
          if stopping then webSocket.goAway()
        }
        WebSocketProtocolHandshakeHandler(onConnect).handleRequest(exchange)
    }

  /** Says goodbye to all clients, and gives the handlers a few seconds to finish. */
  def stop(): Unit = {
    stopping = true
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    val webSockets = open.asScala.toSeq
    webSockets.foreach(_.goAway())
    webSockets.foreach(_.awaitServed(deadline - System.nanoTime()))
  }

  private def refusal(exchange: HttpServerExchange): Option[Int] = {
    val offered = exchange.getProtocol == Protocols.HTTP_1_1 &&
      elements(exchange, Headers.CONNECTION).exists(_.equalsIgnoreCase("upgrade")) &&
      elements(exchange, Headers.UPGRADE).exists(_.equalsIgnoreCase("websocket"))
    val keys = elements(exchange, Headers.SEC_WEB_SOCKET_KEY)
    if !offered then Some(StatusCodes.UPGRADE_REQUIRED)
    else if exchange.getRequestMethod != Methods.GET then Some(StatusCodes.BAD_REQUEST)
    else if elements(exchange, Headers.SEC_WEB_SOCKET_VERSION) != Seq("13") then Some(StatusCodes.UPGRADE_REQUIRED)
    else if keys.size != 1 || !Try(Base64.getDecoder.decode(keys.head)).toOption.exists(_.length == 16) then
      Some(StatusCodes.BAD_REQUEST)
    else None
  }

  private def elements(exchange: HttpServerExchange, name: UndertowHttpString): Seq[String] =
    Option(exchange.getRequestHeaders.get(name)).toSeq
      .flatMap(_.asScala)
      .flatMap(_.split(','))
      .map(_.trim)
      .filter(_.nonEmpty)
}
