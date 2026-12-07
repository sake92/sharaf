/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl (https://github.com/playframework/twirl, api module, Apache License 2.0).
 * Modified for Sharaf: Scala 3 only, cross-built for Scala Native, trimmed to HTML and XML.
 */

package ba.sake.sharaf.html

import scala.collection.immutable

/** XML content. */
class Xml private (elements: immutable.Seq[Xml], text: String) extends BufferedContent[Xml](elements, text) {
  def this(text: String) = this(Nil, if text eq null then "" else text)
  def this(elements: immutable.Seq[Xml]) = this(elements, "")

  def contentType: String = "application/xml"
}

object Xml {

  /** Raw (unescaped) XML. */
  def apply(text: String): Xml = new Xml(text)
}

object XmlFormat extends Format[Xml] {
  def raw(text: String): Xml = Xml(text)

  // Control characters other than tab, newline and carriage return are not allowed in XML, so they are dropped.
  // See https://www.w3.org/International/questions/qa-controls
  def escape(text: String): Xml = {
    val builder = new StringBuilder(text.length)
    var i = 0
    while i < text.length do {
      text.charAt(i) match {
        case '<'                      => builder.append("&lt;")
        case '>'                      => builder.append("&gt;")
        case '&'                      => builder.append("&amp;")
        case '"'                      => builder.append("&quot;")
        case '\''                     => builder.append("&apos;")
        case c @ ('\n' | '\r' | '\t') => builder.append(c)
        case c if c < ' '             =>
        case c                        => builder.append(c)
      }
      i += 1
    }
    Xml(builder.toString)
  }

  val empty: Xml = new Xml("")
  def fill(elements: immutable.Seq[Xml]): Xml = new Xml(elements)
}
