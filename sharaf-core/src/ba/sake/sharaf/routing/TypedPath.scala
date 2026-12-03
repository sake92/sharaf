package ba.sake.sharaf.routing

import java.nio.charset.StandardCharsets.UTF_8
import scala.NamedTuple.{AnyNamedTuple, NamedTuple}
import ba.sake.querson.*
import ba.sake.sharaf.Request

/** A route's path, and optionally its query, written once and used both to match requests and to build links:
  * {{{
  * import TypedPath.*
  *
  * val ShowCustomer = root / "customers" / arg[Int]("id")
  * val Order = root / "customers" / arg[Int]("id") / "orders" / arg[String]("orderId")
  * val Search = root / "customers" ? query[SearchQuery]
  *
  * Routes {
  *   case GET -> ShowCustomer(id)      => ...  // id: Int
  *   case GET -> Order(id, orderId)    => ...
  *   case GET -> Search(query)         => ...  // query: SearchQuery
  * }
  *
  * ShowCustomer.url(42)                         // /customers/42
  * Order.url((id = 1, orderId = "a b"))         // /customers/1/orders/a%20b
  * Search.url(SearchQuery(q = "x"))             // /customers?q=x
  * }}}
  * A route with no values matches as `Customers()` and links as `Customers.url`. With one value, the pattern binds the
  * value and `url` takes it. With more, the pattern binds them by position, and `url` takes a named tuple, so links
  * name every value. The query, if any, comes last and is named `query`; a route has at most one.
  */
sealed abstract class TypedPath private[routing] (
    segments: Vector[TypedPath.Segment],
    queryPart: Option[TypedPath.QueryPart[?]]
) {
  import TypedPath.*

  /** The path parameter values, in order, if `path` matches. */
  protected def matchPath(path: Path): Option[Vector[Any]] =
    if path.segments.length != segments.length then None
    else
      segments.zip(path.segments).foldLeft(Option(Vector.empty[Any])) {
        case (Some(acc), (Literal(value), actual))     => Option.when(value == actual)(acc)
        case (Some(acc), (param: Param[?, ?], actual)) => param.parse(actual).map(acc.appended)
        case (None, _)                                 => None
      }

  protected def render(values: Vector[Any]): String = {
    val it = values.iterator
    val path = segments
      .map {
        case Literal(value) => encodeSegment(value)
        case _: Param[?, ?] => encodeSegment(it.next().toString)
      }
      .mkString("/", "/", "")
    queryPart.fold(path) { part =>
      val qs = part.asInstanceOf[QueryPart[Any]].write(it.next())
      if qs.isEmpty then path else s"$path?$qs"
    }
  }

  protected def tupled(values: Vector[Any]): Any = Tuple.fromArray(values.toArray)
}

object TypedPath {

  sealed trait Segment
  private[routing] final case class Literal(value: String) extends Segment

  /** A typed path parameter, created with [[arg]]. */
  final class Param[N <: String, T] private[routing] (val name: N, private[routing] val parse: String => Option[T])
      extends Segment {

    /** Ends the route with a query: `root / "customers" / arg[Int]("id") ? query[Tab]`. */
    def ?[Q](query: QueryPart[Q]): ParamWithQuery[N, T, Q] = ParamWithQuery(this, query)
  }

  final class ParamOf[T] private[routing] (parse: FromPathParam[T]) {
    def apply[N <: String & Singleton](name: N): Param[N, T] = Param(name, parse.parse)
  }

  /** A path parameter of type `T`, bound as `name`: `arg[Int]("id")`. */
  def arg[T](using parse: FromPathParam[T]): ParamOf[T] = ParamOf(parse)

  /** A route's query, parsed into `Q` with Querson. Created with [[query]]. */
  final class QueryPart[Q] private[routing] (
      private[routing] val read: Request => Q,
      private[routing] val write: Q => String
  )

  /** The query of type `Q`: `root / "customers" ? query[SearchQuery]`. */
  def query[Q <: Product | AnyNamedTuple](using QueryStringRW[Q]): QueryPart[Q] =
    QueryPart(request => request.queryParams[Q], _.toQueryString())

  final class LiteralWithQuery[Q] private[routing] (val literal: String, val query: QueryPart[Q])
  final class ParamWithQuery[N <: String, T, Q] private[routing] (val param: Param[N, T], val query: QueryPart[Q])

  extension (literal: String) {

    /** Ends the route with a query: `root / "customers" ? query[SearchQuery]`. */
    def ?[Q](query: QueryPart[Q]): LiteralWithQuery[Q] = LiteralWithQuery(literal, query)
  }

  /** The empty path, `/`. Routes start from it. */
  val root: Path0 = Path0(Vector.empty)

  private def literal(value: String): Literal = {
    require(value.nonEmpty && !value.contains('/'), s"A path segment must be non-empty and without '/': '$value'")
    Literal(value)
  }

  /** A route without values. */
  final class Path0 private[routing] (segments: Vector[Segment]) extends TypedPath(segments, None) {
    def /(value: String): Path0 = Path0(segments.appended(literal(value)))
    def /[N <: String, T](param: Param[N, T]): Path1[N, T] = Path1(segments.appended(param))
    def /[Q](part: LiteralWithQuery[Q]): QueryPath1[Q] =
      QueryPath1(segments.appended(literal(part.literal)), part.query)
    def /[N <: String, T, Q](part: ParamWithQuery[N, T, Q]): QueryPathN[(N, "query"), (T, Q)] =
      QueryPathN(segments.appended(part.param), part.query)
    def ?[Q](query: QueryPart[Q]): QueryPath1[Q] = QueryPath1(segments, query)

    def url: String = render(Vector.empty)
    def unapply(path: Path): Boolean = matchPath(path).isDefined
  }

  /** A route with one path value. */
  final class Path1[N <: String, T] private[routing] (segments: Vector[Segment]) extends TypedPath(segments, None) {
    def /(value: String): Path1[N, T] = Path1(segments.appended(literal(value)))
    def /[N2 <: String, T2](param: Param[N2, T2]): PathN[(N, N2), (T, T2)] = PathN(segments.appended(param))
    def /[Q](part: LiteralWithQuery[Q]): QueryPathN[(N, "query"), (T, Q)] =
      QueryPathN(segments.appended(literal(part.literal)), part.query)
    def /[N2 <: String, T2, Q](part: ParamWithQuery[N2, T2, Q]): QueryPathN[(N, N2, "query"), (T, T2, Q)] =
      QueryPathN(segments.appended(part.param), part.query)
    def ?[Q](query: QueryPart[Q]): QueryPathN[(N, "query"), (T, Q)] = QueryPathN(segments, query)

    def url(value: T): String = render(Vector(value))
    def unapply(path: Path): Option[T] = matchPath(path).map(_.head.asInstanceOf[T])
  }

  /** A route with several values: built from a named tuple, matched as a tuple. */
  final class PathN[Ns <: Tuple, Vs <: Tuple] private[routing] (segments: Vector[Segment])
      extends TypedPath(segments, None) {
    def /(value: String): PathN[Ns, Vs] = PathN(segments.appended(literal(value)))
    def /[N <: String, T](param: Param[N, T]): PathN[Tuple.Append[Ns, N], Tuple.Append[Vs, T]] =
      PathN(segments.appended(param))
    def /[Q](part: LiteralWithQuery[Q]): QueryPathN[Tuple.Append[Ns, "query"], Tuple.Append[Vs, Q]] =
      QueryPathN(segments.appended(literal(part.literal)), part.query)
    def /[N <: String, T, Q](
        part: ParamWithQuery[N, T, Q]
    ): QueryPathN[Tuple.Append[Tuple.Append[Ns, N], "query"], Tuple.Append[Tuple.Append[Vs, T], Q]] =
      QueryPathN(segments.appended(part.param), part.query)
    def ?[Q](query: QueryPart[Q]): QueryPathN[Tuple.Append[Ns, "query"], Tuple.Append[Vs, Q]] =
      QueryPathN(segments, query)

    def url(values: NamedTuple[Ns, Vs]): String = render(values.toTuple.productIterator.toVector)
    def unapply(path: Path): Option[Vs] = matchPath(path).map(tupled(_).asInstanceOf[Vs])
  }

  /** A route whose only value is its query. Complete: nothing can be appended. */
  final class QueryPath1[Q] private[routing] (segments: Vector[Segment], query: QueryPart[Q])
      extends TypedPath(segments, Some(query)) {
    def url(value: Q): String = render(Vector(value))
    def unapply(path: Path)(using request: Request): Option[Q] =
      matchPath(path).map(_ => query.read(request))
  }

  /** A route with path values and a query, the last value, named `query` in [[url]]. Complete: nothing can be appended.
    */
  final class QueryPathN[Ns <: Tuple, Vs <: Tuple] private[routing] (segments: Vector[Segment], query: QueryPart[?])
      extends TypedPath(segments, Some(query)) {
    def url(values: NamedTuple[Ns, Vs]): String = render(values.toTuple.productIterator.toVector)
    def unapply(path: Path)(using request: Request): Option[Vs] =
      matchPath(path).map(values => tupled(values.appended(query.read(request))).asInstanceOf[Vs])
  }

  /** Percent-encodes a path segment: everything except unreserved characters (RFC 3986). */
  private def encodeSegment(value: String): String = {
    val out = new java.lang.StringBuilder(value.length)
    val bytes = value.getBytes(UTF_8)
    var i = 0
    while i < bytes.length do {
      val b = bytes(i) & 0xff
      val c = b.toChar
      if (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '.' ||
        c == '_' || c == '~'
      then out.append(c)
      else out.append('%').append(Hex(b >> 4)).append(Hex(b & 0xf))
      i += 1
    }
    out.toString
  }

  private val Hex = "0123456789ABCDEF".toCharArray
}
