---
layout: reference.html
title: Routing
description: Sharaf route and path reference
---

# {{ page.title }}

`Routes` wraps a partial function from `(HttpMethod, Path)` to `Response[?]`. A route can access the current request through `Request.current`.

| Form | Match |
| --- | --- |
| `GET -> Path()` | GET on `/` |
| `GET -> Path("cars")` | GET on `/cars` |
| `GET -> Path("cars", id)` | GET on `/cars/{id}`; `id` is a string |
| `GET -> Path("cars", param[Int](id))` | GET on `/cars/{id}` when `id` parses as an integer |
| `(GET \| POST) -> Path("cars")` | GET or POST on `/cars` |
| `GET -> Path("files", segments*)` | GET on `/files` and remaining path segments |

Methods are `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS`, `PATCH`, and `HEAD`. `Path` is a sequence of string segments. A route that does not match falls through to the next case. `Routes.merge(Seq(first, second))` checks routes in that order.

## Path parameter types

`param[T]` reads these types. A value that does not parse does not match, so the next route is tried.

| Type | Example |
| --- | --- |
| `String`, `Int`, `Long`, `UUID` | `param[UUID](id)` |
| Enum of singleton cases that `derives FromPathParam` | `param[Cloud](cloud)` |
| Union, tried from left to right | `param[Int \| String](idOrName)` |
| Any type with a `FromPathParam` instance | `param[MyType](value)` |

The [routes how-to](/howtos/routes.html) covers enum, regex, and custom path parameters, and
[links built from routes](/howtos/routes.html#how-to-build-links-that-cannot-break) with `TypedPath`.

## Matching details

- One trailing slash is ignored: `Path("cars")` matches `/cars` and `/cars/`. `Request.current.rawPath` keeps it.
- Segments are percent-decoded, and are case-sensitive.
- `HEAD` is answered by the matching `GET` route, without the body, unless you define a `HEAD` route.
- A path that exists only for other methods gets `405 Method Not Allowed` with an `Allow` header. See
  [how wrong methods are answered](/howtos/routes.html#how-are-wrong-methods-answered).
- Up to 0.26.0, `HEAD` and wrong methods were unmatched, like an unknown path. There, match `HEAD` with
  `case (GET | HEAD) -> Path("cars")`.
- `OPTIONS` preflight requests are answered when [CORS](/howtos/cors.html) is configured.
- A request that matches no route goes to the server's [`notFoundHandler`](/howtos/not-found.html).
