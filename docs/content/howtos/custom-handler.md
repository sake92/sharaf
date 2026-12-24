---
layout: howto.html
title: Custom Handlers
description: Sharaf How To Write and Combine Handlers
---

# {{ page.title }}

A `SharafHandler` takes a request and returns a response. Handlers that wrap another handler do what other frameworks
call middleware: they run code before and after your routes.

## How to write a handler?

This one adds a header to every response:

```scala
def version(next: SharafHandler): SharafHandler = context =>
  next.handle(context).settingHeader("X-App-Version", "1.2.0")
```

This one answers some requests itself, without calling `next`:

```scala
import sttp.model.StatusCode

def requireApiKey(next: SharafHandler, key: String): SharafHandler = context =>
  val isApi = context.params.path.segments.headOption.contains("api")
  val sentKey = context.request.headers.get(HttpString("X-Api-Key")).flatMap(_.headOption)
  if isApi && !sentKey.contains(key) then Response.withBody("Invalid API key").withStatus(StatusCode.Unauthorized)
  else next.handle(context)
```

`context.params` has the `method` and `path`, and `context.request` is what `Request.current` returns in a route.

## How to use it?

Wrap the routes, and pass the result to the server instead of the routes:

```scala
val handler = version(
  SharafHandler.exceptions(
    requireApiKey(SharafHandler.routes(routes), key = apiKey)
  )
)

PotatehSharafServer(handler, host = "localhost", port = 8181).start()
```

`PotatehSharafServer(routes, ...)` handles exceptions for you. When you pass a handler, add `SharafHandler.exceptions`
yourself, with `ExceptionMapper.json` for a JSON API.

## In what order to combine handlers?

The outermost handler sees the request first and the response last. Use only the ones you need, in this order:

```scala
val handler =
  SharafHandler.accessLog(
    SharafHandler.securityHeaders(
      SharafHandler.cors(
        SharafHandler.gzip(
          SharafHandler.sessions(
            SharafHandler.exceptions(
              SharafHandler.csrf(
                SharafHandler.routes(routes)
              )
            )
          )
        ),
        corsSettings
      )
    )
  )
```

- `accessLog` is outermost, so it logs the final status and the whole duration.
- `securityHeaders`, `cors` and `gzip` are outside `exceptions`, so they apply to error responses too.
- `sessions` is outside `exceptions`, so session changes are saved even when a route fails, and outside `csrf`, which
  reads the token from the session.
- `exceptions` is outside `csrf` and `routes`, because both report errors by throwing.

With `sharaf-pac4j`, `Pac4jSecurityHandler` takes the place of `sessions`.

An exception thrown outside `exceptions`, for example by your own handler, is not turned into a response by your
`ExceptionMapper`. Put a handler that can throw inside it.

The [handlers reference](/reference/handlers.html) lists all built-in handlers.
