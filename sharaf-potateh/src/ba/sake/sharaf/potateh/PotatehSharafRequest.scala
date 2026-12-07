package ba.sake.sharaf.potateh

import java.io.InputStream
import ba.sake.sharaf.*

final class PotatehSharafRequest(
    val underlying: ba.sake.potateh.Request,
    override val bodyLimits: BodyLimits = BodyLimits.default
) extends MultipartRequest {

  override lazy val headers: Map[HttpString, Seq[String]] =
    underlying.headers.fields.groupMap { case (name, _) => HttpString(name) } { case (_, value) => value }

  private[sharaf] override def headerValues(name: HttpString): Option[Seq[String]] = {
    // Allocates nothing without a match, and a one-element Vector for the usual single value.
    val values = underlying.headers.all(name.value)
    if values.isEmpty then None else Some(values)
  }

  override def rawPath: String = underlying.rawPath.getOrElse("/")

  override lazy val queryParamsRaw: Map[String, Seq[String]] =
    UrlEncoded.query(underlying.rawQuery.getOrElse(""), bodyLimits.maxQueryParams)

  override def queryStringRaw: Option[String] =
    underlying.rawQuery.filter(_.nonEmpty)

  override def bodyInputStream: InputStream = underlying.body

  override def toString(): String =
    "PotatehSharafRequest(...)"
}
