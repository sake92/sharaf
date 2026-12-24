package ba.sake.sharaf.exceptions

import sttp.model.{HeaderNames, StatusCode}
import ba.sake.tupson
import ba.sake.formson
import ba.sake.querson
import ba.sake.validson
import ba.sake.sharaf.*
import ProblemDetails.ArgumentProblem
import scala.util.control.NonFatal

/*
Why not HTTP content negotiation?
https://wiki.whatwg.org/wiki/Why_not_conneg
 */

type ExceptionMapper = PartialFunction[Throwable, Response[?]]

object ExceptionMapper {

  /*
  Only the exceptions **caused by sharaf internals** (e.g. parsing/validating request) are exposed.
  For example, if you parser JSON in your handler, that error WILL NOT BE EXPOSED/LEAKED to the user! :)
   */

  val default: ExceptionMapper = {
    case e: PayloadTooLargeException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.PayloadTooLarge)
    case e: BadRequestException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.BadRequest)
    case e: UnsupportedMediaTypeException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.UnsupportedMediaType)
    case e: UnsupportedMethodException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.NotImplemented)
    case e: NotFoundException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.NotFound)
    case e: RejectedException =>
      Response.withBody(e.getMessage).withStatus(StatusCode.Forbidden)
    case e: MethodNotAllowedException =>
      settingAllow(Response.withBody(e.getMessage).withStatus(StatusCode.MethodNotAllowed), e)
    case se: SharafException =>
      Option(se.getCause) match
        case Some(cause) =>
          cause match
            case e: validson.ValidsonException =>
              val fieldValidationErrors = e.errors.mkString("[", "; ", "]")
              Response
                .withBody(s"Validation errors: $fieldValidationErrors")
                .withStatus(StatusCode.UnprocessableEntity)
            case e: querson.QuersonException =>
              Response.withBody(e.getMessage).withStatus(StatusCode.BadRequest)
            case e: tupson.TupsonException =>
              Response.withBody(e.getMessage).withStatus(StatusCode.BadRequest)
            case e: formson.FormsonException =>
              Response.withBody(e.getMessage).withStatus(StatusCode.BadRequest)
            case other =>
              scribe.error("Unhandled exception", other)
              Response.withBody("Server error").withStatus(StatusCode.InternalServerError)
        case None =>
          scribe.error("Unhandled exception", se)
          Response.withBody("Server error").withStatus(StatusCode.InternalServerError)
    case NonFatal(unknown) =>
      scribe.error("Unhandled exception", unknown)
      Response.withBody("Server error").withStatus(StatusCode.InternalServerError)
  }

  val json: ExceptionMapper = {
    case e: PayloadTooLargeException =>
      Response.withBody(ProblemDetails(413, "Payload Too Large", e.getMessage)).withStatus(StatusCode.PayloadTooLarge)
    case e: BadRequestException =>
      Response.withBody(ProblemDetails(400, "Bad Request", e.getMessage)).withStatus(StatusCode.BadRequest)
    case e: UnsupportedMediaTypeException =>
      Response
        .withBody(ProblemDetails(415, "Unsupported Media Type", e.getMessage))
        .withStatus(StatusCode.UnsupportedMediaType)
    case e: UnsupportedMethodException =>
      Response.withBody(ProblemDetails(501, "Not Implemented", e.getMessage)).withStatus(StatusCode.NotImplemented)
    case e: NotFoundException =>
      val problemDetails = ProblemDetails(StatusCode.NotFound.code, "Not Found", e.getMessage)
      Response.withBody(problemDetails).withStatus(StatusCode.NotFound)
    case e: RejectedException =>
      val problemDetails = ProblemDetails(StatusCode.Forbidden.code, "Forbidden", e.getMessage)
      Response.withBody(problemDetails).withStatus(StatusCode.Forbidden)
    case e: MethodNotAllowedException =>
      val problemDetails = ProblemDetails(StatusCode.MethodNotAllowed.code, "Method Not Allowed", e.getMessage)
      settingAllow(Response.withBody(problemDetails).withStatus(StatusCode.MethodNotAllowed), e)
    case se: SharafException =>
      Option(se.getCause) match
        case Some(cause) =>
          cause match
            case e: validson.ValidsonException =>
              val fieldValidationErrors =
                e.errors.map(err => ArgumentProblem(err.path, err.msg, Some(err.value.toString)))
              val problemDetails =
                ProblemDetails(StatusCode.UnprocessableEntity.code,
                  "Validation errors").withInvalidArguments(fieldValidationErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.UnprocessableEntity)
            case e: querson.ParsingException =>
              val parsingErrors = e.errors.map(err => ArgumentProblem(err.path, err.msg, err.value.map(_.toString)))
              val problemDetails =
                ProblemDetails(StatusCode.BadRequest.code, "Invalid query parameters").withInvalidArguments(parsingErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.BadRequest)
            case e: querson.QuersonException =>
              val parsingErrors = List(ArgumentProblem("", e.getMessage, None))
              val problemDetails =
                ProblemDetails(StatusCode.BadRequest.code, "Invalid query parameters").withInvalidArguments(parsingErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.BadRequest)
            case e: tupson.ParsingException =>
              val parsingErrors = e.errors.map(err => ArgumentProblem(err.path, err.msg, err.value.map(_.toString)))
              val problemDetails =
                ProblemDetails(StatusCode.BadRequest.code, "JSON parsing errors").withInvalidArguments(parsingErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.BadRequest)
            case e: tupson.TupsonException =>
              Response
                .withBody(ProblemDetails(StatusCode.BadRequest.code, "JSON parsing error", e.getMessage))
                .withStatus(StatusCode.BadRequest)
            case e: formson.ParsingException =>
              val parsingErrors = e.errors.map(err => ArgumentProblem(err.path, err.msg, err.value.map(_.toString)))
              val problemDetails =
                ProblemDetails(StatusCode.BadRequest.code, "Form parsing errors").withInvalidArguments(parsingErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.BadRequest)
            case e: formson.FormsonException =>
              val parsingErrors = List(ArgumentProblem("", e.getMessage, None))
              val problemDetails =
                ProblemDetails(StatusCode.BadRequest.code, "Form parsing errors").withInvalidArguments(parsingErrors)
              Response.withBody(problemDetails).withStatus(StatusCode.BadRequest)
            case other =>
              scribe.error("Unhandled exception", other)
              Response
                .withBody(ProblemDetails(StatusCode.InternalServerError.code, "Server error", ""))
                .withStatus(StatusCode.InternalServerError)
        case None =>
          scribe.error("Unhandled exception", se)
          Response
            .withBody(ProblemDetails(StatusCode.InternalServerError.code, "Server error", ""))
            .withStatus(StatusCode.InternalServerError)
    case NonFatal(unknown) =>
      scribe.error("Unhandled exception", unknown)
      Response
        .withBody(ProblemDetails(StatusCode.InternalServerError.code, "Server error", ""))
        .withStatus(StatusCode.InternalServerError)
  }

  private def settingAllow[T](response: Response[T], e: MethodNotAllowedException): Response[T] =
    if e.allowedMethods.isEmpty then response
    else response.settingHeader(HeaderNames.Allow, e.allowedMethods.map(_.name).mkString(", "))

}
