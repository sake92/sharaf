---
layout: howto.html
title: Routes
description: Sharaf How To Routes
---

# {{ page.title }}

## How to match on multiple methods?

You can use the `|` operator in a pattern match:
```scala
case (GET | POST) -> Path() =>
...
```
You can always check the [Scala docs](https://docs.scala-lang.org/scala3/book/control-structures.html#handling-multiple-possible-matches-on-one-line)
for more help.

---
If you want to handle all possible methods, just don't use any extractors:
```scala
case method -> Path() =>
...
```
  

## How to match on multiple paths?
You can use the `|` operator in a pattern match:
```scala
case GET -> (Path("hello") | Path("hello-world")) =>
    ...
```
You can always check the [Scala docs](https://docs.scala-lang.org/scala3/book/control-structures.html#handling-multiple-possible-matches-on-one-line)
for more help.

---
If you want to handle all paths that start with "my-prefix/":
```scala
case GET -> Path("my-prefix", segments*) =>
    ...
```

---
If you want to handle all possible paths:
```scala
case GET -> Path(segments*) =>
    ...
```

## How to bind path parameter as an enum?
  
Sharaf needs a `FromPathParam[T]` instance for the `param[T]` extractor.  
It can automatically derive an instance for singleton enums:

```scala
enum Cloud derives FromPathParam:
  case aws, gcp, azure

val routes = Routes:
  case GET -> Path("pricing", param[Cloud](cloud)) =>
    Response.withBody(s"cloud = ${cloud}")
```

## How to bind path parameter as a regex?
  
```scala
val userIdRegex = "user_id_(\\d+)".r

val routes = Routes:
  case GET -> Path("pricing", userIdRegex(userId)) =>
    Response.withBody(s"userId = ${userId}")
```

Note that the `userId` is bound as a `String`.  

You could further match on it, for example:
```scala
val routes = Routes:
  case GET -> Path("pricing", userIdRegex(param[Int](userId))) =>
```
would extract `userId` as an `Int`.


## How to bind a custom path parameter?

Sharaf needs a `FromPathParam[T]` instance available:
```scala
import ba.sake.sharaf.routing.*

given FromPathParam[MyType] with {
  def parse(str: String): Option[MyType] =
    parseMyType(str) // impl here
}

val routes = Routes:
  case GET -> Path("pricing", param[MyType](myType)) =>
    Response.withBody(s"myType = ${myType}")
```

## How to split Routes?
  
When you have lots of routes, you will want to split them into multiple `Routes` handlers.  
Combining them is done with `Routes.merge`.  
The order of routes is preserved, of course:
```scala
val routes: Seq[Routes] = Seq(routes1, routes2, ... )

val allRoutes: Routes = Routes.merge(routes)
```

You can also `extend SharafController` instead of `Routes` directly.
```scala
class MyController1 extends SharafController:
  override def routes: Routes = Routes:
    case ...
class MyController2 extends SharafController:
  override def routes: Routes = Routes:
    case ...
    
val allRoutes = Routes.merge(Seq(new MyController1().routes, new MyController2().routes))
```

## How are wrong methods answered?

With the routes `GET /cars` and `POST /cars`:

- `PUT /cars` gets `405 Method Not Allowed` with the header `Allow: GET, POST, HEAD`
- `HEAD /cars` is answered by the `GET` route, without the body
- `PUT /unknown` gets `404 Not Found`

This works after 0.26.0; earlier versions answer all three as an unknown path.

To find the allowed methods, Sharaf evaluates the patterns and guards of your routes again with other methods, but does
not run the routes. Keep guards fast and free of side effects. A catch-all route such as `case GET -> _` matches every
path, so with it `POST /unknown` is a `405` too.

The `405` is a `MethodNotAllowedException`, so your `ExceptionMapper` can change it. If you build the handler yourself,
wrap the routes with `SharafHandler.exceptions`:

```scala
val handler = SharafHandler.exceptions(SharafHandler.routes(routes), ExceptionMapper.json)
PotatehSharafServer(handler, host = "localhost", port = 8181).start()
```

If your routes are split, combine them with [`Routes.merge`](#how-to-split-routes), so all their methods are known.

## How to build links that cannot break?

Write a route's path once, as a `TypedPath`, and use it both in the routes and to build links. When the path changes,
every link changes with it, and a link with a missing or wrongly typed value does not compile:

```scala
import ba.sake.querson.QueryStringRW
import ba.sake.sharaf.*
import TypedPath.*

case class SearchQuery(q: String = "", page: Int = 1) derives QueryStringRW

object Urls:
  val Customers = root / "customers"
  val ShowCustomer = root / "customers" / param[Int]("id")
  val Order = root / "customers" / param[Int]("id") / "orders" / param[String]("orderId")
  val Search = root / "customers" / "search" ? query[SearchQuery]

import Urls.*

val routes = Routes:
  case GET -> Customers()          => ...
  case GET -> ShowCustomer(id)     => ...  // id: Int
  case GET -> Order(id, orderId)   => ...  // id: Int, orderId: String
  case GET -> Search(query)        => ...  // query: SearchQuery

Customers.url                                 // /customers
ShowCustomer.url(42)                          // /customers/42
Order.url((id = 1, orderId = "a b"))          // /customers/1/orders/a%20b
Search.url(SearchQuery(q = "džemal"))         // /customers/search?q=d%C5%BEemal&page=1
```

- `param[T]("name")` is a path parameter of any type with a [`FromPathParam`](#how-to-bind-a-custom-path-parameter)
  instance: `String`, `Int`, `Long`, `UUID`, enums... It is the same `param` that reads path parameters in `Path(...)`
  patterns.
- `? query[Q]` ends the route with a query, parsed with Querson like `Request.current.queryParams[Q]`. A route has at
  most one query, and nothing can follow it. With path parameters, the query is the last value, named `query`:
  `ShowTab.url((id = 1, query = TabQuery("orders")))`.
- A route without values matches as `Customers()`; with one value, the pattern binds it; with more, the pattern binds
  them in order. Links name every value, as a named tuple, so swapping two values of the same type does not compile
  silently.
- Values are percent-encoded in links and decoded when matched, so `/` or spaces in a value are safe.
- The method stays in the route (`GET -> ...`), so one typed path can serve `GET` and `POST`.

Typed paths and plain `Path(...)` patterns can be mixed in the same `Routes`.
