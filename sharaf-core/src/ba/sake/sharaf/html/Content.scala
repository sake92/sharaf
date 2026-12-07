/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl (https://github.com/playframework/twirl, api module, Apache License 2.0).
 * Modified for Sharaf: Scala 3 only, cross-built for Scala Native, trimmed to HTML and XML.
 */

package ba.sake.sharaf.html

import scala.collection.immutable

/** Content that can be sent as an HTTP response body. */
trait Content {

  /** The rendered content. */
  def body: String

  /** The MIME type of this content, without parameters, e.g. `text/html`. Sharaf adds `charset=utf-8`. */
  def contentType: String
}

/** Content built from either nested elements or a text leaf, not both. The string is built once, on first use, by
  * appending every leaf to a single `StringBuilder`.
  *
  * @param elements
  *   nested elements, rendered in order
  * @param text
  *   formatted text, used when `elements` is empty
  * @tparam A
  *   self-type
  */
abstract class BufferedContent[A <: BufferedContent[A]](
    protected val elements: immutable.Seq[A],
    protected val text: String
) extends Content { this: A =>

  protected def buildString(builder: StringBuilder): Unit =
    if elements.nonEmpty then elements.foreach(_.buildString(builder))
    else builder.append(text)

  // only the top level element builds its string, nested ones append to its builder
  private lazy val builtBody: String = {
    val builder = new StringBuilder()
    buildString(builder)
    builder.toString
  }

  override def toString: String = builtBody

  def body: String = builtBody

  override def equals(obj: Any): Boolean = obj match {
    case other: BufferedContent[?] if this.getClass == other.getClass => body == other.body
    case _                                                            => false
  }

  override def hashCode(): Int = this.getClass.hashCode() + body.hashCode()
}
