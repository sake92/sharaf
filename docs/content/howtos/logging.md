---
layout: howto.html
title: Logging and request IDs
description: Sharaf How To access logs, request IDs and logging with Scribe
---

# {{ page.title }}

Sharaf logs with [Scribe](https://github.com/outr/scribe), which works on the JVM and on Scala Native and needs no
configuration: it writes to the console by default. Use it in your app too:

```scala
scribe.info(s"Created customer ${customer.id}")
```

Unhandled exceptions are logged with `scribe.error`, together with their stack trace.

## Access log

Wrap your handler with `SharafHandler.accessLog` to log one line per request. Put it outermost, so it logs the status
the client actually gets:

```scala
val handler = SharafHandler.accessLog(
  SharafHandler.exceptions(SharafHandler.routes(routes))
)
```

Each request logs a line with the method, path, status and duration, plus the request ID, roughly:

```
INFO ... - GET /customers 200 12ms (requestId: 7f3a9c0e2b5d4a18)
```

The exact layout depends on the Scribe formatter you configure.

The query string is not logged, because it can contain tokens or personal data.

## Request IDs

`accessLog` gives every request an ID. It uses the incoming `X-Request-Id` header (set by a proxy or another service)
when the value is short and made only of letters, digits, `-`, `_` and `.`; otherwise it generates one. The ID is:

- shown on every Scribe log line written while the request is handled, including your own (through Scribe's MDC),
- available as `RequestId.current`, e.g. to show on an error page or pass to another service,
- sent back in the `X-Request-Id` response header.

```scala
case GET -> Path("customers") =>
  scribe.info("Listing customers") // this line shows the request ID too
  callBilling(requestId = RequestId.current)
  ...
```

## Configure the output

Access log lines go to the Scribe logger named `ba.sake.sharaf.AccessLog`. For example, to turn them off:

```scala
scribe.Logger("ba.sake.sharaf.AccessLog").withMinimumLevel(scribe.Level.Warn).replace()
```

See the [Scribe documentation](https://github.com/outr/scribe/wiki) for formats, files and JSON output.

If your app already logs through SLF4J (Logback, Log4j), add `com.outr::scribe-slf4j2` to send SLF4J logs, for example
from Undertow or pac4j, to Scribe, so everything is configured in one place.
