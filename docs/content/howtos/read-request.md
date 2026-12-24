---
layout: howto.html
title: Read the Request
description: Sharaf How To Read Headers, Cookies and Raw Bodies
---

# {{ page.title }}

`Request.current` is the current request, in any route. For typed input see
[query parameters](/howtos/query-params.html), [forms](/howtos/forms.html) and [JSON](/howtos/json.html).

## How to read a header?

A header can be sent more than once, so its value is a `Seq`. Names are case-insensitive:

```scala
val userAgent: Option[String] =
  Request.current.headers.get(HttpString("User-Agent")).flatMap(_.headOption)
```

## How to read and set a cookie?

```scala
case GET -> Path("theme") =>
  val theme = Request.current.cookies.find(_.name == "theme").map(_.value)
  Response.withBody(theme.getOrElse("light"))

case POST -> Path("theme", name) =>
  val cookie = Cookie("theme", name).withPath(Some("/")).withMaxAge(Some(60 * 60 * 24 * 365))
  Response.redirect("/theme").settingCookie(cookie)
```

Without `withPath(Some("/"))` the browser sends the cookie only to URLs under the current one.
Users can change cookies, so keep things like the logged-in user in a [session](/howtos/sessions.html).

## How to read the raw body?

`bodyString` is the body as text. Use it when you need the exact text, for example to check a webhook signature.
It is kept in memory, so you can call `bodyJson` after it:

```scala
case POST -> Path("webhook") =>
  val signature = Request.current.headers.get(HttpString("X-Signature")).flatMap(_.headOption)
  if !signature.exists(isValidSignature(Request.current.bodyString, _)) then
    throw RejectedException("Invalid signature")
  val event = Request.current.bodyJson[Event]
  ...
```

## How to read a large or binary body?

`bodyInputStream` streams the body without loading it into memory:

```scala
import java.nio.file.Files
import java.util.UUID

case PUT -> Path("backups", param[UUID](id)) =>
  Files.copy(Request.current.bodyInputStream, backupsFolder.resolve(id.toString))
  Response.withStatus(StatusCode.NoContent)
```

It can be read once, and not together with `bodyString`, `bodyJson` or `bodyForm`. It has no
[size limit](/reference/request.html#body-size-limits), so set one yourself if clients are not trusted.
For files sent from an HTML form, see [upload a file](/howtos/upload-file.html).
