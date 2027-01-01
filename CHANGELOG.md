## Unreleased

### Breaking
- a path that exists only for other methods is a `405 Method Not Allowed` with an `Allow` header (was `404`). With a
  catch-all like `case GET -> _`, that is every path. Handlers built with `SharafHandler.routes` must be inside
  `SharafHandler.exceptions`, or the 405 becomes a server error
- HEAD is answered by the matching GET route (was `404`)

### New
- `Request.bodyJsonLines[T]` reads newline-delimited JSON lazily; invalid values are a `400`
- `JsonStreamResponse.array` and `.lines` send many JSON values one at a time, as a JSON array or NDJSON
- htmx 4 support: `Request.isHtmxPartial` tells whether to send a fragment or the full page, and there are `HX-Source` and
  `HX-Request-Type` constants. `htmxTarget`, `htmxTriggerId` and `htmxPrompt` return the same values for htmx 2 and 4
- WebSockets on Potateh and Undertow: `Response.webSocket { ws => ... }` with blocking `receive` and `send`. Browsers can connect only
  from the same origin, unless `WebSocketSettings.withAllowedOrigins` says otherwise
- `MethodNotAllowedException.withAllowedMethods`, sent as the `Allow` header by `ExceptionMapper.default` and `json`

### Fixes
- a HEAD route that returns an `InputStream` or `SseSender` releases it: Potateh never closed it, and on Undertow and
  http4s an event stream kept the request running

## 0.26.0

### Breaking
- `sharaf-hepek-components` is removed; define a `ResponseWritable[HtmlPage]` yourself, see the "Scalatags and Hepek" how-to
- `Cookie`, `ProblemDetails`, `ProblemDetails.ArgumentProblem` and `RequestContext` have private constructors: create them
  with the companion factory (e.g. `Cookie(name, value)`) and set the rest with `with*` methods instead of named arguments or `copy`
- `Cookie.sameSite`/`sameSiteMode` are merged into `sameSite: Option[String]`; `discard`, `version` and `comment` are removed
- the `SharafException` subclasses (`NotFoundException`, `BadRequestException`, ...) are plain classes, not case classes,
  and `SharafException` extends `RuntimeException`
- `toSttpQuery` takes Querson's `WriteOptions` instead of the removed `querson.Config`
- requires Tupson 0.37.0, Querson 0.26.0 and Formson 0.26.0

### Fixes
- Scala Native: sessions are held per thread, so concurrent requests on Potateh and http4s no longer see each other's session
- exceptions thrown behind `Pac4jSecurityHandler` keep their status (e.g. 405) instead of becoming a 500

### Internal
- binary compatibility is checked against the last release with MiMa (`deder exec -t mimaReportBinaryIssues`)


## 0.25.0

### Breaking
- `Response.redirect` sends `303 See Other` (was `301`); use `Response.redirectPermanent` for `301`
- `SharafHandler.sessions` creates a session only when a value is set or its ID is needed, so requests that store nothing get no session cookie
- `Patch` moved to Tupson: import `ba.sake.tupson.Patch` instead of `ba.sake.sharaf.Patch`
- static files are no longer sent with `Content-Disposition: attachment`
- JSON and text request bodies are now size-limited too (8 MB by default, see `BodyLimits`)
- 0.25.0 is the last release of `sharaf-http4s` and `sharaf-snunit`; later versions are published only as snapshots
- query strings and URL-encoded forms hold at most 1000 params each by default (`BodyLimits.maxQueryParams`, `maxFormParams`); more are a 400
- core depends on sttp model instead of sttp client; `toSttpMultipart` is removed
- `Request.queryParamsRaw` is a `Map[String, Seq[String]]` (Querson removed `QueryStringMap`); parse errors read like `name: missing`
- `Html` and `Xml` are now `ba.sake.sharaf.html.{Html, Xml}` (adapted from Twirl) instead of `play.twirl.api`; `twirl-api` is no longer a dependency, and `Txt`, `JavaScript` and the `js""` interpolator are gone

### New
- `html""` and `xml""` interpolators work on Scala Native too; add your own format by implementing `ba.sake.sharaf.html.Format`
- `TypedPath`: routes written once, used both to match requests and to build links
- CSRF protection: `SharafHandler.csrf` and `Csrf.token`
- `Flash` messages, and `FormState` for showing a form again with values and errors
- `SharafHandler.securityHeaders` (CSP, HSTS, frame options, referrer and opener policies)
- `SharafHandler.accessLog` with request IDs; logging goes through Scribe
- `SharafHandler.compression` with pluggable encoders, and the JVM `sharaf-brotli` module
- static files: range requests, strong ETags, precompressed files, directory index files and listings
- configurable `BodyLimits`; binary request bodies as `InputStream`
- `Pac4jSecurityConfig.withCentralLogout`
- Querson and Formson no longer need `-Yretain-trees` for default values
- i18n how-to and example

### Fixes
- sessions expire once their age reaches the timeout (it used to be strictly after)

## 0.24.0
- breaking: server constructors take routes first, with named `host`/`port`; Undertow defaults to `127.0.0.1` and a random port
- breaking: Helidon and JDK HttpServer adapters removed
- breaking: CORS is off by default; `RequestParams` is a named tuple
- Potateh server adapter (JVM and Native), now the default in examples
- TLS config shared by Undertow, Potateh and http4s
- streaming gzip and streamed JSON responses
- security hardening: `nosniff` by default, bounded request parsing, safer static files and sessions

## 0.20.0
- JDBC session store
- common validators in validson

## 0.19.0
- `sharaf-pac4j` module
- `SseSender.startPing` for keep-alive

## 0.18.0
- build moved to deder
- http4s on Scala Native

## 0.16.0
- add static files handler
- add classpath resources handler

## 0.15.0
- support sequences of case classes in formson
- add sun net httpserver impl

## 0.14.0
- SSE support
- support for named tuples in query params
- support for named tuples in form params
- support for union types in query params
- support for union types in form params
- add http4s module

## 0.12.1
- add SharafHandler to support middleware logic
- add twirl support with html and xml interpolators

## 0.11.1
- add snunit

## 0.10.0
- add sharaf-helidon
- replace requests with sttp4

## 0.9.3
- support stream resources via geny library
- add cookie utils
- add basic session utils

## 0.9.2
- add support for geny.Writable for streaming responses
- add `bimap` on FormDataRW and QueryStringRW

## 0.9.0
- add HttpMethod enum (breaking change)
  - You can use this regex to find: `case (GET|POST|PUT|DELETE|OPTIONS|PATCH)\(\)` and replace: `case $1`
- add support for response body InputStream
- add support for scalatags doctype

## 0.8.2
- support WebJars

## 0.7.4
- support polymorphic forms

## 0.5.0
- add http header utils

## 0.1.0
- added HTMX utils
- added CORS handler
- improved docs


## 0.0.1
First release.
