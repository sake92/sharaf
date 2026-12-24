---
layout: howto.html
title: Error Responses
description: Sharaf How To Return Error Responses
---

# {{ page.title }}

## How to return 404 for a missing record?

Use `Response.withBodyOpt` with an `Option` and the name of what was looked up:

```scala
case GET -> Path("cars", param[Int](id)) =>
  Response.withBodyOpt(findCar(id), s"Car $id")
```

`Some(car)` is returned with `200 OK`. `None` throws a `NotFoundException`, which becomes a `404 Not Found` with the
message `Car 5 not found`.

You can also throw it yourself, for example before a delete:

```scala
import ba.sake.sharaf.exceptions.*

case DELETE -> Path("cars", param[Int](id)) =>
  if !deleteCar(id) then throw NotFoundException(s"Car $id")
  Response.withStatus(StatusCode.NoContent)
```

The [errors reference](/reference/errors.html) lists the exceptions you can throw and their statuses.

## How to return an error for a broken business rule?

Return the failure as a value from your business logic, and choose the response in the route:

```scala
import sttp.model.StatusCode
import ba.sake.sharaf.exceptions.ProblemDetails

enum CarError:
  case Duplicate(model: String)
  case OutOfStock

def problem(error: CarError): Response[ProblemDetails] = error match
  case CarError.Duplicate(model) =>
    Response
      .withBody(ProblemDetails(409, "Duplicate car", s"$model already exists"))
      .withStatus(StatusCode.Conflict)
  case CarError.OutOfStock =>
    Response
      .withBody(ProblemDetails(409, "Out of stock"))
      .withStatus(StatusCode.Conflict)

case POST -> Path("cars") =>
  addCar(Request.current.bodyJson[Car]) match
    case Right(car)  => Response.withBody(car).withStatus(StatusCode.Created)
    case Left(error) => problem(error)
```

`ProblemDetails` is the same JSON that `ExceptionMapper.json` returns
([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)). `withType`, `withInstance` and `withInvalidArguments` set its
other fields. Set the status on the response too: the one in `ProblemDetails` is only part of the body.

## How to return JSON for unknown URLs?

An exception mapper handles exceptions only. When no route matches, the `notFoundHandler` answers, with plain text by
default, even if you use `ExceptionMapper.json`. For a JSON API pass your own:

```scala
val jsonNotFound: SharafHandler = _ =>
  Response.withBody(ProblemDetails(404, "Not Found")).withStatus(StatusCode.NotFound)

PotatehSharafServer(routes, exceptionMapper = ExceptionMapper.json, notFoundHandler = jsonNotFound)
```

To turn your own exceptions into responses, see [exception handler](/howtos/exception-handler.html).
