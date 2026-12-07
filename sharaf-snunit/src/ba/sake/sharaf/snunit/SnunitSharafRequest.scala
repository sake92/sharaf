package ba.sake.sharaf.snunit

import java.io.{ByteArrayInputStream, InputStream}
import snunit.{Request as SnunitRequest, *}
import ba.sake.sharaf.*

class SnunitSharafRequest(
    underlyingRequest: SnunitRequest,
    override val bodyLimits: BodyLimits = BodyLimits.default
) extends MultipartRequest {

  def headers: Map[HttpString, Seq[String]] =
    val underlyingHeaders = underlyingRequest.headers
    underlyingHeaders.toMap
      .map { (headerName, headerValue) =>
        HttpString(headerName) -> Seq(headerValue)
      }

  override def cookies: Seq[Cookie] =
    val cookieHeaders = Seq.newBuilder[String]
    underlyingRequest.headers.foreach { (name, value) =>
      if name.equalsIgnoreCase("Cookie") then cookieHeaders += value
    }
    CookieHeaders.parse(cookieHeaders.result())

  override lazy val rawPath: String =
    val target = underlyingRequest.target
    val queryAt = target.indexOf('?')
    if queryAt < 0 then target else target.substring(0, queryAt)

  override lazy val queryParamsRaw: Map[String, Seq[String]] =
    UrlEncoded.query(underlyingRequest.query, bodyLimits.maxQueryParams)

  override def queryStringRaw: Option[String] =
    Option(underlyingRequest.query).filter(_.nonEmpty)

  private lazy val bodyBytes = underlyingRequest.contentRaw()

  override lazy val bodyInputStream: InputStream = new ByteArrayInputStream(bodyBytes)

}

object SnunitSharafRequest {

  def create(underlyingRequest: SnunitRequest, bodyLimits: BodyLimits = BodyLimits.default): SnunitSharafRequest =
    SnunitSharafRequest(underlyingRequest, bodyLimits)
}
