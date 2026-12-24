package ba.sake.sharaf.handlers

import java.io.{IOException, InputStream, OutputStream}
import sttp.model.StatusCode
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.{MethodNotAllowedException, NotFoundException, RequestHandlingException}

/** Dispatches requests to `routes`. When only the method does not match, the path decides the answer:
  *   - HEAD is answered by the matching GET route
  *   - other methods throw [[MethodNotAllowedException]] with the methods that the path supports; put this handler inside
  *     [[SharafHandler.exceptions]], which makes the 405 response
  *
  * `notFoundHandler` goes first, so static files behind the routes are still served. Its answer is replaced only when it
  * is a 404 or 405.
  *
  * To find the supported methods, the route patterns and guards are evaluated again with other methods. Route bodies are
  * not run.
  */
class RoutesHandler(routes: Routes, notFoundHandler: SharafHandler) extends SharafHandler {

  override def handle(context: RequestContext): Response[?] = {
    given Request = context.request
    val method = context.params.method
    val definition = routes.definition
    val matched = definition.lift(context.params)
    if method == HttpMethod.HEAD then {
      val answered = matched.orElse(definition.lift((method = HttpMethod.GET, path = context.params.path)))
      releaseStream(answered.getOrElse(handleUnmatched(context)))
    } else matched.getOrElse(handleUnmatched(context))
  }

  /** Servers do not all write, and so close, the body of a HEAD response. An event stream would also never end. */
  private def releaseStream(response: Response[?]): Response[?] = response.body match {
    case Some(stream: InputStream) =>
      stream.close()
      headersOnly(response)
    case Some(json: JsonStreamResponse) =>
      json.close()
      headersOnly(response)
    case Some(sender: SseSender) =>
      sender.invokeOnError(IOException("A HEAD request does not read events"))
      headersOnly(response)
    case _ => response
  }

  private def headersOnly(response: Response[?]): Response[?] =
    response.mapBody((body, rw) => HeadersOnly(rw.headers(body)))

  private def handleUnmatched(context: RequestContext)(using Request): Response[?] = {
    val response =
      try notFoundHandler.handle(context)
      catch {
        case e: (NotFoundException | MethodNotAllowedException) =>
          rejectIfPathMatches(context)
          throw e
      }
    if response.status == StatusCode.NotFound || response.status == StatusCode.MethodNotAllowed then
      rejectIfPathMatches(context)
    response
  }

  private def rejectIfPathMatches(context: RequestContext)(using Request): Unit = {
    val method = context.params.method
    val matching = HttpMethod.values.toSeq.filter(m => m != method && isDefined(m, context.params.path))
    if matching.nonEmpty then {
      val headFromGet = matching.contains(HttpMethod.GET) && !matching.contains(HttpMethod.HEAD)
      val allowed = if headFromGet then matching.appended(HttpMethod.HEAD) else matching
      throw MethodNotAllowedException(s"Method ${method.name} is not allowed").withAllowedMethods(allowed)
    }
  }

  private def isDefined(method: HttpMethod, path: routing.Path)(using Request): Boolean =
    try routes.definition.isDefinedAt((method = method, path = path))
    catch {
      // a TypedPath parses its query after the path has matched
      case _: RequestHandlingException => true
    }
}

/** An empty body with the headers of the body it replaces. */
private final case class HeadersOnly(headers: Seq[(HttpString, Seq[String])])

private object HeadersOnly {
  given ResponseWritable[HeadersOnly] with {
    // Flushing sends the headers now; otherwise Undertow adds a wrong `Content-Length: 0`.
    override def write(value: HeadersOnly, outputStream: OutputStream): Unit = outputStream.flush()
    override def headers(value: HeadersOnly): Seq[(HttpString, Seq[String])] = value.headers
  }
}
