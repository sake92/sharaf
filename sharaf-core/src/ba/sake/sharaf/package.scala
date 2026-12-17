package ba.sake.sharaf

import sttp.model.QueryParams
import ba.sake.sharaf.routing.FromPathParam
import ba.sake.querson
import querson.*

export HttpMethod.*

type ExceptionMapper = exceptions.ExceptionMapper
val ExceptionMapper = exceptions.ExceptionMapper

type Routes = ba.sake.sharaf.routing.Routes
val Routes = ba.sake.sharaf.routing.Routes

val Path = ba.sake.sharaf.routing.Path

type TypedPath = ba.sake.sharaf.routing.TypedPath
val TypedPath = ba.sake.sharaf.routing.TypedPath

/** A path parameter of type `T`. Declares one in a [[TypedPath]]: `root / "users" / param[Int]("id")`, and reads one in
  * a [[Path]] pattern: `case Path("users", param[Int](id))`.
  */
object param:
  def apply[T](using parse: FromPathParam[T]): TypedPath.ParamOf[T] = TypedPath.ParamOf(parse)

  def unapply[T](str: String)(using fp: FromPathParam[T]): Option[T] =
    fp.parse(str)

// html and xml interpolators
export ba.sake.sharaf.html.{Html, Xml, StringInterpolation}

// session re-exports
export ba.sake.sharaf.session.{
  Session,
  Flash,
  Csrf,
  SessionConfig,
  SessionStore,
  SessionImpl,
  InMemorySessionStore,
  NoOpSessionStore
}

// conversions to sttp models
extension [T](value: T)(using rw: querson.QueryStringRW[T])
  def toSttpQuery(options: querson.WriteOptions = querson.WriteOptions.default): QueryParams =
    QueryParams.fromMultiMap(value.toQueryStringMap(options))
