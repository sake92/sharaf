---
layout: howto.html
title: Query Parameters
description: Sharaf How To Query Parameters
---

# {{ page.title }}

Sharaf parses query parameters with [Querson](https://github.com/sake92/querson).
Its README covers all supported types, error messages and writing options.

## How to bind query parameter as an enum?
  
Sharaf needs a `QueryStringRW[T]` instance for query params.  
It can automatically derive an instance for singleton enums:

```scala
enum Cloud derives QueryStringRW:
  case aws, gcp, azure

case class MyQueryParams(
  cloud: Cloud
) derives QueryStringRW
```
  
## How to bind optional query parameter?
  
The first option is to set the parameter to `Option[T]`:
```scala
case class MyQP(mandatory: String, opt: Option[Int]) derives QueryStringRW
```
If you make a request with params `?mandatory=abc`, `opt` will have value of `None`.

---
The second option is to set the parameter to some default value:
```scala
case class MyQP2(mandatory: String, opt: Int = 42) derives QueryStringRW
```
Here if you make a request with params `?mandatory=abc` the `opt` will have value of `42`.

> Querson reads defaults from the compiler-generated default methods, so no extra scalac flag is needed.
> Releases up to 0.24.x needed the `-Yretain-trees` scalac flag for this.

## How to bind sequence query parameter?
  
Set the parameter to `Seq[T]`:
```scala
case class MyQP(seq: Seq[Int]) derives QueryStringRW
```

Let's consider a few possible requests with these query params:
- `?` (empty) -> `seq` will be empty `Seq()`
- `?seq=123` -> `seq` will be `Seq(123)`
- `?seq[]=123&seq[]=456` -> `seq` will be `Seq(123, 456)`
- `?seq[1]=123&seq[0]=456` -> `seq` will be `Seq(456, 123)` (note it is sorted here)

## How to bind a comma-separated query parameter?

Annotate the sequence with `@delimited` to read it from one value, split on a separator:
```scala
import ba.sake.querson.*

case class TagSearch(@delimited(",") tags: Seq[String]) derives QueryStringRW
```

- `?tags=scala,web` -> `tags` will be `Seq("scala", "web")`
- `?tags=scala,web&tags=native` -> `tags` will be `Seq("scala", "web", "native")`

It works for `Seq`, `List`, `Vector` and `Set` fields. Empty items are skipped, and fields without the annotation are
not split. See [delimited sequences](https://github.com/sake92/querson#delimited-sequences).

## How to bind composite query parameter?

You can make a common query params class and use it in multiple top-level query params, or standalone:
```scala
case class PageQP(page: Int, size: Int) derives QueryStringRW
case class MyQP(q: String, p: PageQP) derives QueryStringRW
```

Sharaf is quite lenient when parsing the query parameters, so all these combinations will work:
- `?q=abc&p.page=0&p.size=10` -> object style
- `?q=abc&p[page]=0&p[size]=10` -> brackets style
- `?q=abc&p[page]=0&p.size=10` -> mixed style (dont)

## How to share query parameters without a prefix?

Annotate a nested case class with `@flatten` to read its fields as if they were declared in the enclosing class:
```scala
import ba.sake.querson.*

case class Paging(page: Int = 1, size: Int = 20) derives QueryStringRW
case class ProductSearch(q: String, @flatten paging: Paging) derives QueryStringRW
```
`?q=abc&page=2` -> `ProductSearch("abc", Paging(2, 20))`

See [flattening](https://github.com/sake92/querson#flattening), and
[paging and filtering](/howtos/paging.html) for a complete example.

## How to keep unknown query parameters?

Query parameters that no field reads are ignored. Collect them with an `@other` field:
```scala
import ba.sake.querson.*

case class Listing(q: String, @other rest: Map[String, Seq[String]]) derives QueryStringRW
```
`?q=abc&utm_source=mail` -> `Listing("abc", Map("utm_source" -> Seq("mail")))`

See [other params](https://github.com/sake92/querson#other-params).

## How to bind an enum whose cases have fields?

The case name is read from the `@type` key. Rename the key with `@discriminator`:
```scala
import ba.sake.querson.*

@discriminator("kind")
enum PriceFilter derives QueryStringRW:
  case Range(min: Int, max: Int = 100)
  case Exact(value: Int)

case class PriceSearch(price: PriceFilter) derives QueryStringRW
```
`?price.kind=Range&price.min=10` -> `PriceSearch(PriceFilter.Range(10, 100))`

See [sum types](https://github.com/sake92/querson#sum-types).

## How to bind a custom query parameter?

Map an existing instance. `emap` can reject a value with a message:
```scala
import ba.sake.querson.*

case class Email(value: String)
object Email:
  given QueryStringRW[Email] = QueryStringRW[String].emap { s =>
    Either.cond(s.contains('@'), Email(s), "must contain @")
  }(_.value)
```

Use `bimap` when no check is needed, or when the conversion throws for an invalid value:
```scala
given QueryStringRW[java.util.Currency] =
  QueryStringRW[String].bimap(java.util.Currency.getInstance)(_.getCurrencyCode)
```

Then you can use it:
```scala
case class UserSearch(email: Email) derives QueryStringRW
```
`?email=abc` is answered with `400 Bad Request`, and the error `email: must contain @, got "abc"`.

See [custom types](https://github.com/sake92/querson#custom-types).

---
Note that Sharaf can automatically derive an instance for singleton enums.
