
# Sharaf :nut_and_bolt: 

[![Web Frameworks Benchmark](https://web-frameworks-benchmark.vercel.app/frameworks/scala/sharaf/badge.svg)](https://web-frameworks-benchmark.vercel.app/frameworks/scala/sharaf/)
[![HTTP Arena](https://img.shields.io/endpoint?url=https://http-arena.com/badge/sharaf/h1.json)](https://http-arena.com/#type=emerging,flagship,experimental&tuned=0)

Your new favorite, simple, intuitive, batteries-included scala3 web framework.

Documentation at https://sake92.github.io/sharaf/

Hello world example:
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.sharaf.*
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes {
  case GET -> Path("hello", name) =>
    Response.withBody(s"Hello $name")
}

PotatehSharafServer(routes, host = "localhost", port = 8181).start()
```



## Features

- Routes as pattern matches, plus [`TypedPath`](https://sake92.github.io/sharaf/howtos/routes.html) for routes that also build links
- Typed [query params](https://sake92.github.io/sharaf/tutorials/query-params.html), [forms](https://sake92.github.io/sharaf/tutorials/forms.html) and
  [JSON](https://sake92.github.io/sharaf/tutorials/json.html), with [validation](https://sake92.github.io/sharaf/tutorials/validation.html)
- Server-rendered [HTML](https://sake92.github.io/sharaf/tutorials/html.html) with `html""`, and [htmx](https://sake92.github.io/sharaf/tutorials/htmx.html) fragments
- [Form handling](https://sake92.github.io/sharaf/tutorials/forms.html) with CSRF protection, flash messages and `FormState` for showing errors
- [Authentication and authorization](https://sake92.github.io/sharaf/howtos/authorization.html) with pac4j, and in-memory or JDBC sessions
- [Security headers](https://sake92.github.io/sharaf/howtos/security-headers.html), [access logs](https://sake92.github.io/sharaf/howtos/logging.html) with request IDs,
  and [gzip/brotli compression](https://sake92.github.io/sharaf/howtos/response-compression.html)
- [Static files](https://sake92.github.io/sharaf/tutorials/static-files.html) with range requests, ETags and precompressed files
- [Server-sent events](https://sake92.github.io/sharaf/tutorials/sse.html),
  [WebSockets](https://sake92.github.io/sharaf/tutorials/websockets.html), [SQL](https://sake92.github.io/sharaf/tutorials/sql.html) and
  [testing](https://sake92.github.io/sharaf/tutorials/tests.html) guides

## OpenAPI-first APIs

Generate models and Sharaf routes from an OpenAPI document with [OpenApi4s](https://github.com/sake92/openapi4s):
see the [OpenAPI tutorial](https://sake92.github.io/sharaf/tutorials/openapi.html) or the
[API starter](https://github.com/sake92/sharaf-api-starter).

## Native executables

Build the Potateh example with [GraalVM Native Image](examples/scala-cli/hello-potateh-graalvm.scala) or
[Scala Native](examples/scala-cli/hello-potateh-native.scala); see the
[measured footprint](docs/content/reference/native-footprint.md).

## AWS Lambda

The [AWS Lambda starter](https://github.com/sake92/sharaf-aws-lambda-starter) runs a JVM Sharaf app on Lambda,
with container packaging and Terraform.

## Cheatsheet

### Route Matching

```scala
// matches /hello/world
case GET -> Path("hello", "world") =>

// matches/hello/:name where name is a dynamic String variable
case GET -> Path("hello", name) =>

// matches/hello/:id where id is a dynamic Int variable
case GET -> Path("hello", param[Int](id)) =>

// matches a GET or POST request to /hello
case (GET | POST) -> Path("hello") =>

// matches any path that starts with /hello, e.g. /hello/a/b/c
case GET -> Path("hello", segments*) =>

// matches/hello/:cloud where cloud is a dynamic Cloud enum variable
enum Cloud derives FromPathParam:
  case aws, gcp, azure
...
case GET -> Path("hello", param[Cloud](cloud)) =>

// matches /hello/user_id_:userId where userId is a dynamic String variable
// here we use a Regex extractor
val userIdRegex = "user_id_(\\d+)".r
...
case GET -> Path("hello", userIdRegex(userId)) =>
```

### Handling Query Params

```scala
// raw map of query params: Map[String, Seq[String]]
val qp = Request.current.queryParamsRaw

// query params parsed into a case class
case class SearchParams(q: String, perPage: Int) derives QueryStringRW
val qp = Request.current.queryParams[SearchParams]

// query params parsed into a case class with validation
case class SearchParams(q: String, perPage: Int) derives QueryStringRW
object SearchParams {
  given Validator[SearchParams] = Validator.derived[SearchParams].notBlank(_.q)
}
val qp = Request.current.queryParamsValidated[SearchParams]

// query params parsed into a named tuple
val qp = Request.current.queryParams[(q: String, perPage: Int)]

// query params parsed into a named tuple with union type
val qp = Request.current.queryParams[(id: Int | String)]

// query params parsed into a union of named tuples
val qp = Request.current.queryParams[(firstName: String) | (lastName: String)]
```



### Handling Form Data

```scala
// raw map of form data: SeqMap[String, Seq[FormValue]]
val formData = Request.current.bodyFormRaw

// form data parsed into a case class
case class SearchParams(q: String, perPage: Int) derives FormDataRW
val formData = Request.current.bodyForm[SearchParams]

// form data parsed into a case class with validation
case class SearchParams(q: String, perPage: Int) derives FormDataRW
object SearchParams {
  given Validator[SearchParams] = Validator.derived[SearchParams].notBlank(_.q)
}
val formData = Request.current.bodyFormValidated[SearchParams]

// form data parsed into a named tuple
val formData = Request.current.bodyForm[(q: String, perPage: Int)]

// form data parsed into a named tuple with union type
val formData = Request.current.bodyForm[(id: Int | String)]

// form data parsed into a union of named tuples
val formData = Request.current.bodyForm[(firstName: String) | (lastName: String)]
```


### Handling JSON Data

```scala
// raw JSON syntax tree: ba.sake.tupson.Json
val jsonData = Request.current.bodyJsonRaw

// JSON parsed into a case class
case class SearchParams(q: String, perPage: Int) derives JsonRW
val jsonData = Request.current.bodyJson[SearchParams]

// JSON parsed into a case class with validation
case class SearchParams(q: String, perPage: Int) derives JsonRW
object SearchParams {
  given Validator[SearchParams] = Validator.derived[SearchParams].notBlank(_.q)
}
val jsonData = Request.current.bodyJsonValidated[SearchParams]

// JSON parsed into a named tuple
val jsonData = Request.current.bodyJson[(q: String, perPage: Int)]

// JSON parsed into a named tuple with union type
val jsonData = Request.current.bodyJson[(id: Int | String)]

// JSON parsed into a union of named tuples
val jsonData = Request.current.bodyJson[(firstName: String) | (lastName: String)]
```

### Returning HTML

```scala
case GET -> Path() =>
  Response.withBody(IndexView)
...
// use safe html"" interpolator
// works very well in combo with HTMX
def IndexView =
  html"""
    <!DOCTYPE html>
    <html lang="en">
    <body>
    <div>
        <p>Welcome!</p>
        <a href="/hello/Bob">Hello world</a>
    </div>
    </body>
    </html>
  """
```

### Server Sent Events

```scala
case GET -> Path("sse-events") =>
  val sseSender = SseSender()
  Thread.ofVirtual().start(() => {
    for i <- 1 to 5 do
      sseSender.send(
        ServerSentEvent.Message(
          data = html"""<div>event${i}</div>""".toString
        )
      )
      Thread.sleep(1_000)
    sseSender.send(ServerSentEvent.Done())
  })
  Response.withBody(sseSender)
```
