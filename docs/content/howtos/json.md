---
layout: howto.html
title: JSON
description: Sharaf How To JSON
---

# {{ page.title }}

Sharaf reads and writes JSON with [Tupson](https://sake92.github.io/tupson/).
See the [JSON tutorial](/tutorials/json.html) for a complete API. The examples below use these imports:

```scala
import ba.sake.sharaf.*
import ba.sake.tupson.*
```

## How to handle optional and missing fields?

```scala
case class NewCar(
    brand: String,
    nickname: Option[String],
    tags: Seq[String],
    quantity: Int = 1
) derives JsonRW
```

`{"brand": "Fiat"}` is read as `NewCar("Fiat", None, Seq(), 1)`:

- a field with a default uses the default when its key is missing
- a missing `Option` is `None`, and a missing collection is empty
- any other missing field is an error, answered with `400 Bad Request`

Unknown keys are ignored. `None` is written as `null`.
To tell a missing key from `null`, see [PATCH requests](/howtos/patch-requests.html).

## How to use an enum?

An enum without fields is a JSON string:

```scala
enum Fuel derives JsonRW:
  case Petrol, Diesel, Electric

case class Engine(fuel: Fuel) derives JsonRW
// {"fuel": "Diesel"}
```

## How to use a type with several shapes?

Use an enum or sealed trait whose cases have fields. The case name is in the `@type` key, which `@discriminator` renames:

```scala
@discriminator("kind")
enum Payment derives JsonRW:
  case Card(number: String)
  case Transfer(iban: String)

case class Order(item: String, payment: Payment) derives JsonRW
// {"item": "book", "payment": {"kind": "Transfer", "iban": "BA39"}}
```

With a sealed trait, only the trait has a `JsonRW`. Return a case as the trait: `Response.withBody(circle: Shape)`.

## How to use a custom type?

Map an existing instance. `emap` can reject a value with a message, and `bimap` maps it without a check:

```scala
case class Email(value: String)
object Email:
  given JsonRW[Email] = JsonRW[String].emap { s =>
    Either.cond(s.contains('@'), Email(s), "must contain @")
  }(_.value)
```

## How to return JSON without a class?

Use a named tuple:

```scala
Response.withBody((id = 1, status = "created"))
// {"id": 1, "status": "created"}
```

To read JSON whose structure you don't know, use `Request.current.bodyJsonRaw`. It returns a `Json` value; see
[dynamic JSON](https://sake92.github.io/tupson/reference/dynamic-json.html).

## How to return JSON errors?

Pass `exceptionMapper = ExceptionMapper.json` to the server. The body `{"brand": 1}` then gets `400 Bad Request` with:

```json
{
  "status": 400,
  "title": "JSON parsing errors",
  "detail": "",
  "type": null,
  "instance": null,
  "invalidArguments": [
    { "path": "$.brand", "reason": "expected String, got 1", "value": "1" }
  ]
}
```

See [error responses](/howtos/error-responses.html) for your own errors, and
[validation](/tutorials/validation.html) for rules such as "must be positive".
