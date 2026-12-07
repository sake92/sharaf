package ba.sake.sharaf.undertow

import java.io.InputStream
import scala.jdk.CollectionConverters.*
import io.undertow.server.HttpServerExchange
import ba.sake.sharaf.*

final class UndertowSharafRequest(
    val underlyingHttpServerExchange: HttpServerExchange,
    override val bodyLimits: BodyLimits = BodyLimits.default
) extends MultipartRequest {

  def headers: Map[HttpString, Seq[String]] =
    val hMap = underlyingHttpServerExchange.getRequestHeaders
    hMap.getHeaderNames.asScala.map { name =>
      HttpString(name.toString) -> hMap.get(name).asScala.toSeq
    }.toMap

  override lazy val rawPath: String =
    java.net.URI.create(underlyingHttpServerExchange.getRequestURI).getRawPath

  override lazy val queryParamsRaw: Map[String, Seq[String]] =
    UrlEncoded.query(underlyingHttpServerExchange.getQueryString, bodyLimits.maxQueryParams)

  override def queryStringRaw: Option[String] =
    Option(underlyingHttpServerExchange.getQueryString).filter(_.nonEmpty)

  override def bodyInputStream: InputStream = underlyingHttpServerExchange.getInputStream

  override def toString(): String =
    "UndertowSharafRequest(...)"
}
