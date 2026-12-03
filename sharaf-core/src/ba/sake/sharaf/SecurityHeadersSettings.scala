package ba.sake.sharaf

/** Response headers added by [[SharafHandler.securityHeaders]]. A header set to `None` is not sent.
  *
  * The handler never overrides a header the response already sets or removes, so a route can relax, tighten or drop
  * one header (for example its own `Content-Security-Policy`) without changing these settings.
  *
  * Defaults are similar to Play's `SecurityHeadersFilter` and Helmet:
  *   - `Content-Security-Policy`: only same-origin resources, no plugins, no framing, forms post to the same origin
  *   - `Strict-Transport-Security`: one year; browsers ignore it on plain HTTP responses
  *   - `X-Content-Type-Options`: `nosniff`
  *   - `X-Frame-Options`: `DENY`, for browsers that ignore CSP `frame-ancestors`
  *   - `Referrer-Policy`: `strict-origin-when-cross-origin`
  *   - `Cross-Origin-Opener-Policy`: `same-origin`
  *   - `Permissions-Policy`: not sent
  */
final class SecurityHeadersSettings private (
    val contentSecurityPolicy: Option[String],
    val strictTransportSecurity: Option[String],
    val contentTypeOptions: Option[String],
    val frameOptions: Option[String],
    val referrerPolicy: Option[String],
    val crossOriginOpenerPolicy: Option[String],
    val permissionsPolicy: Option[String]
) {

  def withContentSecurityPolicy(value: Option[String]): SecurityHeadersSettings =
    copy(contentSecurityPolicy = value)

  def withStrictTransportSecurity(value: Option[String]): SecurityHeadersSettings =
    copy(strictTransportSecurity = value)

  def withContentTypeOptions(value: Option[String]): SecurityHeadersSettings =
    copy(contentTypeOptions = value)

  def withFrameOptions(value: Option[String]): SecurityHeadersSettings =
    copy(frameOptions = value)

  def withReferrerPolicy(value: Option[String]): SecurityHeadersSettings =
    copy(referrerPolicy = value)

  def withCrossOriginOpenerPolicy(value: Option[String]): SecurityHeadersSettings =
    copy(crossOriginOpenerPolicy = value)

  def withPermissionsPolicy(value: Option[String]): SecurityHeadersSettings =
    copy(permissionsPolicy = value)

  /** The headers to send, in a fixed order. */
  private[sharaf] def headers: Seq[(name: HttpString, value: String)] =
    Seq(
      SecurityHeadersSettings.ContentSecurityPolicy -> contentSecurityPolicy,
      SecurityHeadersSettings.StrictTransportSecurity -> strictTransportSecurity,
      SecurityHeadersSettings.ContentTypeOptions -> contentTypeOptions,
      SecurityHeadersSettings.FrameOptions -> frameOptions,
      SecurityHeadersSettings.ReferrerPolicy -> referrerPolicy,
      SecurityHeadersSettings.CrossOriginOpenerPolicy -> crossOriginOpenerPolicy,
      SecurityHeadersSettings.PermissionsPolicy -> permissionsPolicy
    ).collect { case (name, Some(value)) => (name = name, value = value) }

  private def copy(
      contentSecurityPolicy: Option[String] = contentSecurityPolicy,
      strictTransportSecurity: Option[String] = strictTransportSecurity,
      contentTypeOptions: Option[String] = contentTypeOptions,
      frameOptions: Option[String] = frameOptions,
      referrerPolicy: Option[String] = referrerPolicy,
      crossOriginOpenerPolicy: Option[String] = crossOriginOpenerPolicy,
      permissionsPolicy: Option[String] = permissionsPolicy
  ) = new SecurityHeadersSettings(
    contentSecurityPolicy,
    strictTransportSecurity,
    contentTypeOptions,
    frameOptions,
    referrerPolicy,
    crossOriginOpenerPolicy,
    permissionsPolicy
  )

  override def toString: String = s"""
    SecurityHeadersSettings(
      contentSecurityPolicy = $contentSecurityPolicy,
      strictTransportSecurity = $strictTransportSecurity,
      contentTypeOptions = $contentTypeOptions,
      frameOptions = $frameOptions,
      referrerPolicy = $referrerPolicy,
      crossOriginOpenerPolicy = $crossOriginOpenerPolicy,
      permissionsPolicy = $permissionsPolicy
    )
  """
}

object SecurityHeadersSettings:
  private[sharaf] val ContentSecurityPolicy = HttpString("Content-Security-Policy")
  private[sharaf] val StrictTransportSecurity = HttpString("Strict-Transport-Security")
  private[sharaf] val ContentTypeOptions = HttpString("X-Content-Type-Options")
  private[sharaf] val FrameOptions = HttpString("X-Frame-Options")
  private[sharaf] val ReferrerPolicy = HttpString("Referrer-Policy")
  private[sharaf] val CrossOriginOpenerPolicy = HttpString("Cross-Origin-Opener-Policy")
  private[sharaf] val PermissionsPolicy = HttpString("Permissions-Policy")

  val default: SecurityHeadersSettings = new SecurityHeadersSettings(
    contentSecurityPolicy = Some(
      "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'"
    ),
    strictTransportSecurity = Some("max-age=31536000"),
    contentTypeOptions = Some("nosniff"),
    frameOptions = Some("DENY"),
    referrerPolicy = Some("strict-origin-when-cross-origin"),
    crossOriginOpenerPolicy = Some("same-origin"),
    permissionsPolicy = None
  )
