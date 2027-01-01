package ba.sake.sharaf

import scala.concurrent.duration.*

final class WebSocketSettings private (
    val maxMessageBytes: Int,
    val pingInterval: FiniteDuration,
    val allowedOrigins: Set[String]
) {

  /** Limits a received message. A larger one closes the connection with code 1009. */
  def withMaxMessageBytes(maxMessageBytes: Int): WebSocketSettings = copy(maxMessageBytes = maxMessageBytes)

  /** A client that is silent for this long is pinged, and dropped after as long again. */
  def withPingInterval(pingInterval: FiniteDuration): WebSocketSettings = copy(pingInterval = pingInterval)

  /** Origins allowed besides the server's own, such as `https://app.example.com`. `*` allows all. */
  def withAllowedOrigins(allowedOrigins: Set[String]): WebSocketSettings = copy(allowedOrigins = allowedOrigins)

  private def copy(
      maxMessageBytes: Int = maxMessageBytes,
      pingInterval: FiniteDuration = pingInterval,
      allowedOrigins: Set[String] = allowedOrigins
  ): WebSocketSettings =
    new WebSocketSettings(maxMessageBytes, pingInterval, allowedOrigins)
}

object WebSocketSettings {

  /** Messages up to 1 MiB, a ping after 30 seconds of silence, and only the server's own origin. */
  val default: WebSocketSettings = new WebSocketSettings(1024 * 1024, 30.seconds, Set.empty)
}
