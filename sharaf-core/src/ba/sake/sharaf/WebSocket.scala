package ba.sake.sharaf

import java.io.OutputStream
import java.util.Locale
import sttp.model.HeaderNames
import ba.sake.sharaf.exceptions.{RejectedException, SharafException}

/** One WebSocket connection, valid while the handler passed to [[Response.webSocket]] runs.
  *
  * It is blocking: receive only on the thread that runs the handler, and send or close from any thread. Pings are
  * answered, and closing is noticed, while the handler is receiving.
  */
trait WebSocket {

  /** Waits for the next message; None once the WebSocket is closed, by either side or by a broken connection. */
  def receive(): Option[WebSocketMessage]

  /** Sends a text message. Throws [[exceptions.WebSocketClosedException]] if the WebSocket is closed. */
  def send(text: String): Unit

  /** Sends a binary message. Throws [[exceptions.WebSocketClosedException]] if the WebSocket is closed. */
  def send(bytes: Array[Byte]): Unit

  /** Starts closing, unless the WebSocket is closed already. Waits for a send in progress, which may be stuck if the
    * client does not read; see [[abort]].
    */
  def close(code: Int = 1000, reason: String = ""): Unit

  /** Drops the connection at once, without a closing handshake. It never waits, so any thread can use it to get rid of
    * a client that does not read: a blocked `send` fails and `receive` returns None.
    */
  def abort(): Unit

  /** Receives messages until the WebSocket is closed. */
  final def foreach(handle: WebSocketMessage => Unit): Unit = {
    var message = receive()
    while message.isDefined do {
      handle(message.get)
      message = receive()
    }
  }
}

/** A complete message; fragments are already joined. */
sealed trait WebSocketMessage

object WebSocketMessage {

  final class Text private (val value: String) extends WebSocketMessage
  object Text {
    def apply(value: String): Text = new Text(value)
    def unapply(message: Text): Some[String] = Some(message.value)
  }

  /** Holds `value` without copying it. */
  final class Binary private (val value: Array[Byte]) extends WebSocketMessage
  object Binary {
    def apply(value: Array[Byte]): Binary = new Binary(value)
    def unapply(message: Binary): Some[Array[Byte]] = Some(message.value)
  }
}

/** The body of a [[Response.webSocket]] response. Server adapters that support WebSockets match on it. */
final class WebSocketUpgrade private[sharaf] (
    private[sharaf] val settings: WebSocketSettings,
    private[sharaf] val handle: WebSocket => Unit
)

object WebSocketUpgrade {

  given ResponseWritable[WebSocketUpgrade] with {
    // Only adapters without WebSocket support try to write it.
    override def write(value: WebSocketUpgrade, outputStream: OutputStream): Unit =
      throw SharafException("This server does not support WebSockets")
    override def headers(value: WebSocketUpgrade): Seq[(HttpString, Seq[String])] = Seq.empty
  }

  private val OriginHeader = HttpString(HeaderNames.Origin)
  private val HostHeader = HttpString(HeaderNames.Host)

  /** Any site can open a WebSocket with the user's cookies, and neither CORS nor the CSRF handler covers that. Clients
    * that are not browsers send no Origin.
    */
  private[sharaf] def checkOrigin(request: Request, settings: WebSocketSettings): Unit =
    request.headerValues(OriginHeader).getOrElse(Seq.empty).foreach { value =>
      val origin = value.toLowerCase(Locale.ROOT)
      val host = request.headerValues(HostHeader).flatMap(_.headOption).map(_.toLowerCase(Locale.ROOT))
      // The scheme is not compared: behind a TLS-terminating proxy the server does not know it.
      val sameOrigin = host.exists(h => origin == s"https://$h" || origin == s"http://$h")
      val allowed = settings.allowedOrigins.exists(o => o == "*" || o.equalsIgnoreCase(origin))
      if !sameOrigin && !allowed then throw RejectedException("WebSocket origin is not allowed")
    }
}
