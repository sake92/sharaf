package ba.sake.sharaf.pac4j

import org.pac4j.core.context.WebContext
import org.pac4j.core.http.adapter.HttpActionAdapter
import org.pac4j.core.exception.http.{HttpAction, WithContentAction, WithLocationAction}
import sttp.model.StatusCode
import ba.sake.sharaf.Response

/** Converts pac4j [[HttpAction]]s to Sharaf [[Response]] objects, keeping their status, location and content. */
final class SharafHttpActionAdapter extends HttpActionAdapter:

  override def adapt(action: HttpAction, context: WebContext): AnyRef =
    val status = Response.withStatus(StatusCode.unsafeApply(action.getCode))
    val withLocation = action match
      case a: WithLocationAction => status.settingHeader("Location", a.getLocation)
      case _                     => status
    val response = action match
      case a: WithContentAction if a.getContent != null && a.getContent.nonEmpty => withLocation.withBody(a.getContent)
      case _                                                                     => withLocation
    context match
      case sharafContext: SharafWebContext => sharafContext.supplementResponse(response)
      case _                               => response
