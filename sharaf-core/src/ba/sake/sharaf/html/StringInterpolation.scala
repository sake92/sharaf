/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl (https://github.com/playframework/twirl, api module, Apache License 2.0).
 * Modified for Sharaf: Scala 3 only, cross-built for Scala Native, trimmed to HTML and XML.
 */

package ba.sake.sharaf.html

/** The `html` and `xml` string interpolators. Interpolated values are escaped, nested `Html`/`Xml` is kept as is:
  * {{{
  * val name = "<Martin>"
  * html"<div>Hello $name</div>" // <div>Hello &lt;Martin&gt;</div>
  * }}}
  */
implicit class StringInterpolation(val sc: StringContext) extends AnyVal {
  def html(args: Any*): Html = HtmlFormat.interpolate(sc, args)
  def xml(args: Any*): Xml = XmlFormat.interpolate(sc, args)
}
