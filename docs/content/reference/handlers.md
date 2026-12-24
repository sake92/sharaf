---
layout: reference.html
title: Request handlers
description: Sharaf handler factories, defaults, and composition
---

# {{ page.title }}

A `SharafHandler` takes a `RequestContext` and returns a `Response[?]`. The companion object provides these factories. See [custom handlers](/howtos/custom-handler.html) for writing your own, and for the order to combine them in.

| Factory | Behavior |
| --- | --- |
| `routes(routes, notFoundHandler)` | Dispatches matching application routes and delegates unmatched requests to the fallback. After 0.26.0, `HEAD` is answered by the matching `GET` route, and a path that exists only for other methods gets `405 Method Not Allowed` with an `Allow` header; put it inside `exceptions`, which makes that response. |
| `files(directoryPath, notFoundHandler, directoryListing)` | Serves GET and HEAD from an existing filesystem directory and delegates missing files to the fallback. A directory serves its `index.html`, after redirecting to a trailing `/`. Directory listing is off by default. Honors single byte `Range` requests (with `If-Range`) on GET; `FilesHandler(..., enableRangeRequests = false)` turns them off. |
| `classpathResources(rootPath, notFoundHandler)` | Serves packaged resources and delegates misses to the fallback. |
| `exceptions(next, exceptionMapper)` | Maps exceptions from the wrapped handler using `ExceptionMapper.default` unless a mapper is supplied. |
| `cors(next, corsSettings)` | Handles CORS using `CorsSettings.default` by default. Passing `CorsSettings.disabled` returns the wrapped handler unchanged. Server routes convenience methods disable CORS by default. |
| `accessLog(next)` | Logs one line per request with Scribe and gives each request an ID (`X-Request-Id`, `RequestId.current`, Scribe MDC). Put it outermost. See [logging and request IDs](/howtos/logging.html). |
| `csrf(next, exempt)` | Rejects POST, PUT, PATCH and DELETE requests without the session's `Csrf.token` (form field `_csrf` or header `X-CSRF-Token`) with 403. Put it inside `sessions`. See [security](/howtos/security.html#protect-browser-forms). |
| `securityHeaders(next, settings)` | Adds CSP, HSTS, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` and `Cross-Origin-Opener-Policy` using `SecurityHeadersSettings.default` by default. Headers the response already sets or removes are left alone. See [security headers](/howtos/security-headers.html). |
| `gzip(next, settings)` | Streams gzip compression for eligible responses when the client accepts gzip. See [response compression](/howtos/response-compression.html) for media types and settings. |
| `compression(next, settings)` | Streams eligible responses through the best of `settings.encoders` that the client accepts; gzip only by default. The optional JVM module `sharaf-brotli` adds a brotli encoder. See [response compression](/howtos/response-compression.html). |
| `sessions(next, store, config)` | Enables sessions with `SessionConfig.default` and an in-memory store by default. Pass `Some(store)` to provide a session store. Also needed for `Flash` messages. |

Routes, files, and classpath resources default to `DefaultNotFoundHandler`, which returns `404 Not Found`. A fallback receives the original request.

This composition tries application routes first, then packaged assets, then files on disk. The outer exception handler covers all three. The filesystem directory named `public` must exist at startup.

```scala
import java.nio.file.Paths
import ba.sake.sharaf.*

val handler = SharafHandler.exceptions(
  SharafHandler.routes(
    routes,
    SharafHandler.classpathResources("public", SharafHandler.files(Paths.get("public")))
  )
)
```

### Directories and listings

When a request names a directory, `FilesHandler` serves its first existing `indexFiles` entry (by default `Seq("index.html")`). A directory URL without a trailing slash, such as `/blog`, is redirected with `301` to `./blog/` (the query string is kept), so relative links in the page resolve inside the directory.

With no index file, the request goes to the fallback, unless `directoryListing = true`. Then the handler renders a plain HTML listing with folders first, then files, each sorted by name, plus size and modification time. That is handy when previewing a static site locally. Names starting with `.` are left out of the listing unless `listHiddenFiles = true`. This only hides them from the listing: they are still served when requested by name. Symlinks that point outside the root are never listed.

```scala
import java.nio.file.Paths
import ba.sake.sharaf.*

val preview = SharafHandler.files(Paths.get("site/output"), directoryListing = true)
```

The optional JVM module `sharaf-pac4j` provides `Pac4jSecurityHandler` for authentication and authorization. It dispatches the configured callback and logout paths using `Pac4jCallbackHandler` and `Pac4jLogoutHandler`. See [production security](/howtos/security.html) for configuration and persistent sessions.
