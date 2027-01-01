package ba.sake.sharaf.potateh

import java.io.OutputStream
import java.net.InetSocketAddress
import ba.sake.potateh.{Server, ServerConfig}
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.{BadRequestException, UnsupportedMethodException}
import sttp.model.StatusCode

final class PotatehSharafServer private (config: ServerConfig, startServer: ServerConfig => Server) {
  private var server: Option[Server] = None
  private var stopped = false

  def start(): Unit = synchronized {
    require(server.isEmpty && !stopped, "Server has already been started or stopped")
    server = Some(startServer(config))
  }

  def port: Int = synchronized {
    server.getOrElse(throw new IllegalStateException("Server has not been started")).address.getPort
  }

  def stop(): Unit = {
    val running = synchronized {
      stopped = true
      server
    }
    running.foreach(_.stop())
  }

  def withConfig(value: ServerConfig): PotatehSharafServer =
    new PotatehSharafServer(value, startServer)
}

object PotatehSharafServer {
  private val serverOptionsResponse =
    PotatehConversions.toResponse(Response.withStatus(StatusCode.NoContent), "OPTIONS")

  def apply(
      routes: Routes,
      host: String = "127.0.0.1",
      port: Int = 0,
      corsSettings: CorsSettings = CorsSettings.disabled,
      exceptionMapper: ExceptionMapper = ExceptionMapper.default,
      notFoundHandler: SharafHandler = SharafHandler.DefaultNotFoundHandler,
      bodyLimits: BodyLimits = BodyLimits.default
  ): PotatehSharafServer = {
    val config = defaultConfig(host, port, bodyLimits)
    val handler = SharafHandler.exceptions(
      SharafHandler.cors(SharafHandler.routes(routes, notFoundHandler), corsSettings),
      exceptionMapper
    )
    new PotatehSharafServer(config, value => startServer(value, handler, exceptionMapper, bodyLimits))
  }

  def apply(handler: SharafHandler, host: String, port: Int): PotatehSharafServer =
    apply(handler, host, port, BodyLimits.default)

  def apply(handler: SharafHandler, host: String, port: Int, bodyLimits: BodyLimits): PotatehSharafServer = {
    val config = defaultConfig(host, port, bodyLimits)
    new PotatehSharafServer(config, value => startServer(value, handler, ExceptionMapper.default, bodyLimits))
  }

  /** Potateh's own body limit must not be lower than Sharaf's, or raising Sharaf's would have no effect. */
  private def defaultConfig(host: String, port: Int, bodyLimits: BodyLimits): ServerConfig = {
    val limits = ServerConfig.Default.limits
    val serverMax = limits.maxBodyBytes.map(_.max(bodyLimits.largest))
    ServerConfig.Default
      .withBindAddress(new InetSocketAddress(host, port))
      .withLimits(limits.withMaxBodyBytes(serverMax))
  }

  private def startServer(
      config: ServerConfig,
      handler: SharafHandler,
      bootstrapMapper: ExceptionMapper,
      bodyLimits: BodyLimits
  ): Server = {
    val handle: ba.sake.potateh.Request => ba.sake.potateh.Response = underlying => {
      if underlying.method == "OPTIONS" && underlying.target == "*" then {
        underlying.body.transferTo(OutputStream.nullOutputStream())
        serverOptionsResponse
      } else {
        val request = PotatehSharafRequest(underlying, bodyLimits)
        underlying.onResponseComplete(request.closeUploads())
        val context =
          try {
            val method = PotatehConversions.parseMethod(underlying.method)
            val path = RequestDecoding.path(underlying.rawPath.getOrElse(""))
            Right(RequestContext((method = method, path = path), request))
          } catch {
            case error: BadRequestException        => Left(error)
            case error: UnsupportedMethodException => Left(error)
          }
        val response = context match {
          case Right(value) => handler.handle(value)
          case Left(error)  => bootstrapMapper.applyOrElse(error, (unmapped: Throwable) => throw unmapped)
        }
        val converted = PotatehConversions.toResponse(response, underlying.method)
        response.body match {
          case Some(upgrade: WebSocketUpgrade) => PotatehWebSocket.upgrade(underlying, upgrade, converted.headers)
          case _                               => converted
        }
      }
    }
    Server.start(config)(handle)
  }

}
