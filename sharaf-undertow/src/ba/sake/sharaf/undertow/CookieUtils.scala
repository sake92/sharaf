package ba.sake.sharaf.undertow

import ba.sake.sharaf.Cookie
import io.undertow.server.handlers.{Cookie as UndertowCookie, CookieImpl as UndertowCookieImpl}

object CookieUtils {

  def fromUndertow(c: UndertowCookie): Cookie =
    Cookie(c.getName, c.getValue)
      .withPath(Option(c.getPath))
      .withDomain(Option(c.getDomain))
      .withMaxAge(Option(c.getMaxAge).map(_.toInt))
      .withExpires(Option(c.getExpires).map(_.toInstant))
      .withSecure(c.isSecure)
      .withHttpOnly(c.isHttpOnly)
      .withSameSite(Option(c.getSameSiteMode))

  def toUndertow(c: Cookie): UndertowCookie = {
    import java.util.Date
    val cookie = new UndertowCookieImpl(c.name, c.value)
    c.path.foreach(cookie.setPath)
    c.domain.foreach(cookie.setDomain)
    c.maxAge.foreach(ma => cookie.setMaxAge(ma))
    c.expires.foreach(e => cookie.setExpires(Date.from(e)))
    cookie.setSecure(c.secure)
    cookie.setHttpOnly(c.httpOnly)
    c.sameSite.foreach(cookie.setSameSiteMode)
    cookie
  }

}
