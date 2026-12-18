package ba.sake.sharaf.exceptions

import java.net.URI
import ba.sake.tupson.*

/** An RFC 9457 problem details body (https://www.rfc-editor.org/rfc/rfc9457#section-3.1). Create one with
  * `ProblemDetails(status, title, detail)` and set the other members with the `with*` methods.
  *
  * @param status
  *   HTTP status code
  * @param title
  *   short summary
  * @param type
  *   general error description URL
  * @param instance
  *   this particular error's URL
  */
final case class ProblemDetails private (
    status: Int,
    title: String,
    detail: String = "",
    `type`: Option[URI] = None,
    instance: Option[URI] = None,
    invalidArguments: Seq[ProblemDetails.ArgumentProblem] = Seq.empty
) derives JsonRW {
  def withStatus(status: Int): ProblemDetails = copy(status = status)
  def withTitle(title: String): ProblemDetails = copy(title = title)
  def withDetail(detail: String): ProblemDetails = copy(detail = detail)
  def withType(`type`: Option[URI]): ProblemDetails = copy(`type` = `type`)
  def withInstance(instance: Option[URI]): ProblemDetails = copy(instance = instance)
  def withInvalidArguments(invalidArguments: Seq[ProblemDetails.ArgumentProblem]): ProblemDetails =
    copy(invalidArguments = invalidArguments)
}

object ProblemDetails {
  def apply(status: Int, title: String): ProblemDetails = new ProblemDetails(status, title)
  def apply(status: Int, title: String, detail: String): ProblemDetails = new ProblemDetails(status, title, detail)

  /** A problem with one request argument: a query parameter, form field or JSON value.
    *
    * @param path
    *   where the argument is, e.g. `$.name`
    * @param value
    *   the rejected value, if any
    */
  final case class ArgumentProblem private (
      path: String,
      reason: String,
      value: Option[String] = None
  ) derives JsonRW {
    def withPath(path: String): ArgumentProblem = copy(path = path)
    def withReason(reason: String): ArgumentProblem = copy(reason = reason)
    def withValue(value: Option[String]): ArgumentProblem = copy(value = value)
  }

  object ArgumentProblem {
    def apply(path: String, reason: String, value: Option[String]): ArgumentProblem =
      new ArgumentProblem(path, reason, value)
  }
}
