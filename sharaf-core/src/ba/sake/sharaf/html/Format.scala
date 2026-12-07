/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl (https://github.com/playframework/twirl, api module, Apache License 2.0).
 * Modified for Sharaf: Scala 3 only, cross-built for Scala Native, trimmed to HTML and XML.
 */

package ba.sake.sharaf.html

import scala.collection.immutable
import scala.reflect.ClassTag

/** Defines how values are integrated into content of type `T`, escaping them where needed to prevent injection (e.g.
  * cross-site scripting).
  *
  * Implement it to add your own format and interpolator:
  * {{{
  * extension (sc: StringContext) def js(args: Any*): JavaScript = JavaScriptFormat.interpolate(sc, args)
  * }}}
  */
trait Format[T] {

  /** Integrates `text` as is, without escaping. */
  def raw(text: String): T

  /** Integrates `text` after escaping special characters, e.g. for HTML `<` becomes `&lt;`. */
  def escape(text: String): T

  /** Empty content. */
  def empty: T

  /** Content made of `elements`, in order. */
  def fill(elements: immutable.Seq[T]): T

  /** Interpolates `args` into the parts of `sc`. Parts are kept raw and each argument is displayed:
    *   - `T` is kept as is,
    *   - `null`, `()` and `None` are empty,
    *   - `Some(v)` is `v`,
    *   - collections and arrays display each of their elements,
    *   - anything else is escaped from its `toString`.
    */
  final def interpolate(sc: StringContext, args: Seq[Any])(using ClassTag[T]): T = {
    StringContext.checkLengths(args, sc.parts)
    val parts = sc.parts.iterator
    val values = args.iterator
    val builder = List.newBuilder[T]
    builder += raw(parts.next())
    while parts.hasNext do {
      builder += display(values.next())
      builder += raw(parts.next())
    }
    fill(builder.result())
  }

  private def display(value: Any)(using tag: ClassTag[T]): T = value match {
    case null                     => empty
    case tag(content)             => content
    case ()                       => empty
    case None                     => empty
    case Some(v)                  => display(v)
    case text: String             => escape(text)
    case values: immutable.Seq[?] => fill(values.map(display))
    case values: IterableOnce[?]  => fill(values.iterator.map(display).toList)
    case values: Array[?]         => fill(values.iterator.map(display).toList)
    case other                    => escape(other.toString)
  }
}
