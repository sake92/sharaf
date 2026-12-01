package ba.sake.sharaf.pac4j

import org.pac4j.core.context.FrameworkParameters
import ba.sake.sharaf.{HttpMethod, Request, RequestContext}

/** pac4j [[FrameworkParameters]] for one Sharaf request.
  *
  * Holds the request's single [[SharafWebContext]]: [[SharafWebContext.factory]] hands this same instance to pac4j, so
  * every cookie and header pac4j sets ends up in one place.
  */
final class SharafFrameworkParameters(
    val request: Request,
    val fullUrl: String,
    val method: HttpMethod
) extends FrameworkParameters:
  val webContext: SharafWebContext = SharafWebContext(request, fullUrl, method)

object SharafFrameworkParameters:
  def apply(context: RequestContext): SharafFrameworkParameters =
    new SharafFrameworkParameters(context.request, SharafWebContext.fullUrl(context), context.params.method)
