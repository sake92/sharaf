//> using dep ba.sake::sharaf-potateh:0.25.0
//> using dep io.github.iltotore::iron:3.3.2

import ba.sake.querson.*
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.ExceptionMapper
import ba.sake.sharaf.potateh.PotatehSharafServer
import io.github.iltotore.iron.*
import io.github.iltotore.iron.constraint.all.*

// Refinement failures become ordinary query param errors, e.g. `term: Should not be blank`
given [A, C](using rw: QueryStringRW[A], constraint: RuntimeConstraint[A, C]): QueryStringRW[A :| C] =
  rw.emap(_.refineEither[C])(identity)

type SearchTerm = String :| Not[Blank]
case class SearchQuery(term: SearchTerm) derives QueryStringRW

val routes = Routes {
  case GET -> Path("search") =>
    Response.withBody(Request.current.queryParams[SearchQuery].term)
}

PotatehSharafServer(routes, host = "localhost", port = 8181, exceptionMapper = ExceptionMapper.json).start()
