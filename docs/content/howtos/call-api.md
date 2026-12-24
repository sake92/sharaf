---
layout: howto.html
title: Call Another API
description: Sharaf How To Call Another HTTP API
---

# {{ page.title }}

Use [sttp client](https://sttp.softwaremill.com/en/stable/) to send HTTP requests from your application. The
`tupson-sttp` module adds JSON bodies that use the same `JsonRW` as your routes.

If the other API has an OpenAPI contract, [OpenApi4s can generate the client](/tutorials/openapi.html) for you.

Create a file `call_api.sc` and paste this code into it. It also starts a small API to call, so it runs on its own:

<!-- example:start examples/scala-cli/call_api.sc -->
```scala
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
```
<!-- example:end -->

Run it with `scala call_api.sc`, then try:

```sh
curl http://localhost:8181/authors/Orwell   # 200
curl http://localhost:8181/authors/broken   # 502, the other API failed
curl http://localhost:8181/authors/slow     # 504, after 5 seconds
```

## How to avoid the name clash with Sharaf?

Both `sttp.client4.*` and `ba.sake.sharaf.*` have a `Request` and a `Response`. Put the calls in a class of their own,
like `BooksClient`, and import sttp inside it or in a separate file. Your routes then also stay free of HTTP details.

## How to send query parameters?

Write them as a case class with a `QueryStringRW`, as for your own routes, and add them with `toSttpQuery()`:

```scala
uri"$baseUrl/books".addParams(BookQuery("Orwell", page = 2).toSttpQuery())
// http://localhost:8182/books?author=Orwell&page=2
```

Sequences are written as `tags[0]=a&tags[1]=b` by default. If the other API expects `tags=a&tags=b`, pass options:

```scala
import ba.sake.querson.{SeqWriteMode, WriteOptions}

query.toSttpQuery(WriteOptions.default.withSeqWriteMode(SeqWriteMode.NoBrackets))
```

Values inside `uri"..."` are encoded for you, so never build URLs by joining strings.

## How to handle errors?

`asJsonOrFail` throws when the status is not 2xx or the JSON does not match. Connection problems and timeouts throw too.
All of them are `SttpClientException`s, so one `ExceptionMapper` can turn them into `502` and `504` responses, as in the
example. Without it they are a `500`.

When an error is an expected result, such as a `404` for an unknown book, use `asJson`, which returns an `Either`.

## How to set timeouts?

By default sttp waits 30 seconds for a connection and one minute for a response, and your user waits just as long. Set
shorter limits: `connectionTimeout` on the backend, and `readTimeout` on each request.

Create one backend for the whole application, because it keeps connections open to reuse them. In tests, start a small
Sharaf server on port `0` as the other API, and pass its URL to the client. See [tests](/tutorials/tests.html).
