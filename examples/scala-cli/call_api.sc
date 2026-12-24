//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0
//> using dep ba.sake::tupson-sttp:0.37.0

import scala.concurrent.duration.*
import sttp.client4.{BackendOptions, DefaultSyncBackend, SttpClientException, SyncBackend}
import sttp.model.StatusCode
import ba.sake.querson.QueryStringRW
import ba.sake.tupson.JsonRW
import ba.sake.sharaf.*
import ba.sake.sharaf.exceptions.ProblemDetails
import ba.sake.sharaf.potateh.PotatehSharafServer

case class Book(title: String, year: Int) derives JsonRW
case class BookQuery(author: String, page: Int = 1) derives QueryStringRW

class BooksClient(baseUrl: String, backend: SyncBackend):
  // imported only here, because sttp and Sharaf both have a Request and a Response
  import sttp.client4.*
  import ba.sake.sttp.tupson.*

  def search(query: BookQuery): Seq[Book] =
    basicRequest
      .get(uri"$baseUrl/books".addParams(query.toSttpQuery()))
      .readTimeout(5.seconds)
      .response(asJsonOrFail[Seq[Book]])
      .send(backend)
      .body

  def add(book: Book): Book =
    basicRequest
      .post(uri"$baseUrl/books")
      .body(asJson(book))
      .readTimeout(5.seconds)
      .response(asJsonOrFail[Book])
      .send(backend)
      .body

// stands in for the other API, so that the example runs on its own
val booksApi = PotatehSharafServer(
  Routes:
    case GET -> Path("books") =>
      val query = Request.current.queryParams[BookQuery]
      if query.author == "slow" then Thread.sleep(6000)
      if query.author == "broken" then throw RuntimeException("broken")
      Response.withBody(Seq(Book(s"A book by ${query.author}", 1945)))
    case POST -> Path("books") =>
      Response.withBody(Request.current.bodyJson[Book])
  ,
  host = "localhost",
  port = 8182
)
booksApi.start()

// create one backend when the application starts, and share it
val backend = DefaultSyncBackend(BackendOptions.connectionTimeout(2.seconds))
val books = BooksClient("http://localhost:8182", backend)

val routes = Routes:
  case GET -> Path("authors", author) =>
    Response.withBody(books.search(BookQuery(author)))
  case POST -> Path("books") =>
    Response.withBody(books.add(Request.current.bodyJson[Book]))

val upstreamErrors: ExceptionMapper = {
  case e: SttpClientException.TimeoutException =>
    scribe.warn("The books API is too slow", e)
    Response.withBody(ProblemDetails(504, "The books API is too slow")).withStatus(StatusCode.GatewayTimeout)
  case e: SttpClientException =>
    scribe.warn("The books API failed", e)
    Response.withBody(ProblemDetails(502, "The books API failed")).withStatus(StatusCode.BadGateway)
}

PotatehSharafServer(
  routes,
  host = "localhost",
  port = 8181,
  exceptionMapper = upstreamErrors.orElse(ExceptionMapper.json)
).start()

println("Server started at http://localhost:8181")
