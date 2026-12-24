package ba.sake.sharaf

import sttp.model.StatusCode
import ba.sake.sharaf.routing.{RequestParams, Routes}
import ba.sake.sharaf.handlers.*
import ba.sake.sharaf.session.{SessionHandler, SessionStore, SessionConfig, InMemorySessionStore}

trait SharafHandler:
  def handle(context: RequestContext): Response[?]

object SharafHandler:

  val DefaultNotFoundHandler: SharafHandler =
    _ => Response.withStatus(StatusCode.NotFound).withBody("Not Found")

  /** Dispatches requests to `routess`, and unmatched ones to `notFoundHandler`. HEAD is answered by the matching GET
    * route. A path that exists only for other methods is a 405 with an `Allow` header; put this inside [[exceptions]],
    * which makes that response. See [[ba.sake.sharaf.handlers.RoutesHandler]].
    */
  def routes(
      routess: Routes,
      notFoundHandler: SharafHandler = DefaultNotFoundHandler
  ): SharafHandler =
    RoutesHandler(routess, notFoundHandler)

  /** Serves files from `directoryPath`; see [[ba.sake.sharaf.handlers.FilesHandler]]. A directory serves its
    * `index.html`; set `directoryListing = true` to list directories that have none (off by default). With
    * `precompressed = Seq("br", "gzip")`, `app.js.br` or `app.js.gz` is served for `app.js` when the client accepts it.
    */
  def files(
      directoryPath: java.nio.file.Path,
      notFoundHandler: SharafHandler = DefaultNotFoundHandler,
      directoryListing: Boolean = false,
      precompressed: Seq[String] = Seq.empty
  ): SharafHandler =
    FilesHandler(directoryPath, notFoundHandler, directoryListing = directoryListing, precompressed = precompressed)

  def classpathResources(
      rootPath: String,
      notFoundHandler: SharafHandler = DefaultNotFoundHandler
  ): SharafHandler =
    ClasspathResourcesHandler(rootPath, notFoundHandler)

  def exceptions(
      wrappedHandler: SharafHandler,
      exceptionMapper: ExceptionMapper = ExceptionMapper.default
  ): SharafHandler =
    ExceptionHandler(exceptionMapper, wrappedHandler)

  def cors(next: SharafHandler, corsSettings: CorsSettings = CorsSettings.default): SharafHandler =
    if corsSettings eq CorsSettings.disabled then next
    else CorsHandler(corsSettings, next)

  /** Logs one line per request with Scribe and gives each request an ID (from `X-Request-Id`, or generated), available
    * as [[RequestId.current]], in Scribe's MDC and in the response's `X-Request-Id` header. Put it outermost, so it logs
    * the final status.
    */
  def accessLog(next: SharafHandler): SharafHandler =
    AccessLogHandler(next)

  /** Rejects POST, PUT, PATCH and DELETE requests without the session's [[ba.sake.sharaf.session.Csrf.token]] (403).
    * Put it inside [[sessions]]. Requests matching `exempt`, such as a bearer-token API, are not checked.
    */
  def csrf(next: SharafHandler, exempt: RequestContext => Boolean = _ => false): SharafHandler =
    CsrfHandler(next, exempt)

  /** Adds security response headers (CSP, HSTS, `X-Content-Type-Options`, ...) from `settings`. A header the response
    * already sets or removes is left alone, so routes can override one header.
    */
  def securityHeaders(
      next: SharafHandler,
      settings: SecurityHeadersSettings = SecurityHeadersSettings.default
  ): SharafHandler =
    SecurityHeadersHandler(settings, next)

  /** Compresses eligible response bodies with gzip when the request accepts it.
    *
    * Compression is streamed to the response body. For that reason the compressed response length is not known in
    * advance and HTTP/1.1 adapters may use chunked transfer encoding.
    */
  def gzip(next: SharafHandler, settings: GzipSettings = GzipSettings.default): SharafHandler =
    GzipHandler(settings, next)

  /** Encodes eligible response bodies with the best of `settings.encoders` that the request accepts.
    *
    * The highest `Accept-Encoding` quality wins, and ties go to the encoder listed first. Like [[gzip]], the encoded
    * body is streamed, so its length is not known in advance.
    */
  def compression(next: SharafHandler, settings: CompressionSettings = CompressionSettings.default): SharafHandler =
    CompressionHandler(settings, next)

  def sessions(
      next: SharafHandler,
      store: Option[SessionStore] = None,
      config: SessionConfig = SessionConfig.default
  ): SharafHandler =
    SessionHandler(store.getOrElse(InMemorySessionStore(config)), config, next)

/** What a [[SharafHandler]] gets for one request: the parsed method and path, and the request itself. */
final class RequestContext private (
    val params: RequestParams,
    val request: Request
) {
  def withParams(params: RequestParams): RequestContext = new RequestContext(params, request)
  def withRequest(request: Request): RequestContext = new RequestContext(params, request)

  override def toString: String = s"RequestContext(params=$params, request=$request)"
}

object RequestContext {
  def apply(params: RequestParams, request: Request): RequestContext = new RequestContext(params, request)
}
