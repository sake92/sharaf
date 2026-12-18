package ba.sake.sharaf

import java.time.Instant

/** An HTTP cookie. Create one with `Cookie(name, value)` and set attributes with the `with*` methods, e.g.
  * `Cookie("session", id).withPath(Some("/")).withHttpOnly(true)`.
  *
  * @param sameSite
  *   the `SameSite` attribute: `Strict`, `Lax` or `None`
  */
final case class Cookie private (
    name: String,
    value: String,
    path: Option[String] = None,
    domain: Option[String] = None,
    maxAge: Option[Int] = None,
    expires: Option[Instant] = None,
    secure: Boolean = false,
    httpOnly: Boolean = false,
    sameSite: Option[String] = None
) {
  def withName(name: String): Cookie = copy(name = name)
  def withValue(value: String): Cookie = copy(value = value)
  def withPath(path: Option[String]): Cookie = copy(path = path)
  def withDomain(domain: Option[String]): Cookie = copy(domain = domain)
  def withMaxAge(maxAge: Option[Int]): Cookie = copy(maxAge = maxAge)
  def withExpires(expires: Option[Instant]): Cookie = copy(expires = expires)
  def withSecure(secure: Boolean): Cookie = copy(secure = secure)
  def withHttpOnly(httpOnly: Boolean): Cookie = copy(httpOnly = httpOnly)
  def withSameSite(sameSite: Option[String]): Cookie = copy(sameSite = sameSite)
}

object Cookie {
  def apply(name: String, value: String): Cookie = new Cookie(name, value)
}
