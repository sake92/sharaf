/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl (https://github.com/playframework/twirl, api module, Apache License 2.0).
 * Modified for Sharaf: Scala 3 only, cross-built for Scala Native, trimmed to HTML and XML.
 */

package ba.sake.sharaf.html

import scala.collection.immutable

/** HTML content. A leaf holds either safe text or unsafe text that is escaped when the body is built. */
class Html private[html] (elements: immutable.Seq[Html], text: String, escape: Boolean)
    extends BufferedContent[Html](elements, text) {
  def this(text: String) = this(Nil, if text eq null then "" else text, false)
  def this(elements: immutable.Seq[Html]) = this(elements, "", false)

  // Escaping happens here, straight into the final builder, so escaped leaves need no intermediate strings.
  protected override def buildString(builder: StringBuilder): Unit =
    if elements.nonEmpty then elements.foreach(_.buildString(builder))
    else if escape then {
      var i = 0
      while i < text.length do {
        text.charAt(i) match {
          case '<'  => builder.append("&lt;")
          case '>'  => builder.append("&gt;")
          case '"'  => builder.append("&quot;")
          case '\'' => builder.append("&#x27;")
          case '&'  => builder.append("&amp;")
          case c    => builder.append(c)
        }
        i += 1
      }
    } else builder.append(text)

  def contentType: String = "text/html"
}

object Html {

  /** Raw (unescaped) HTML. */
  def apply(text: String): Html = new Html(text)
}

object HtmlFormat extends Format[Html] {
  def raw(text: String): Html = Html(text)
  def escape(text: String): Html = new Html(Nil, text, true)
  val empty: Html = new Html("")
  def fill(elements: immutable.Seq[Html]): Html = new Html(elements)
}
