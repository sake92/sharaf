# TODO

Fullstack feature gaps (vs Play, http4s, Cask, ...), sorted from easiest to hardest.
Out of scope on purpose: streaming, actors, background jobs, mailers, effect systems, WebSockets.

- [x] **Security headers handler**: `SharafHandler.securityHeaders(next, settings)` with safe defaults
  (CSP, HSTS, `X-Content-Type-Options`, `Referrer-Policy`, `X-Frame-Options`), alongside `cors`.
  Needed today because the only option is pac4j's `SECURITYHEADERS`.
- [x] **Form field error helpers**: e.g. `errors.forField("name")` so views stop filtering by `$.field` by hand
  (see `examples/fullstack/src/views/ShowFormPage.scala`). Keep submitted values when re-rendering the form.
- [x] **Flash messages**: one-request messages after a redirect, built on `Session`
  (write the message, then read and delete it on the next request). Helper for templates.
- [x] ~~**Health endpoint and graceful shutdown**~~: won't do. Health checks are app routes; Potateh already stops
  gracefully (`shutdownGrace`); Undertow left as is.
  Was: documented liveness/readiness pattern; `stop()` waits for in-flight
  requests to finish (with a timeout); show a shutdown-hook example.
- [x] **Access logging and request IDs**: `SharafHandler.accessLog(next)` logs method, path, status and duration;
  reads or creates `X-Request-Id`, puts it on the response and makes it available to the request.
- [x] **Body size limits and timeouts in the server**: options on `UndertowSharafServer` for max body size and
  timeouts; oversized bodies get a clean `413 Payload Too Large` before parsing.
- [x] ~~**Content negotiation**~~: won't do (see `ExceptionMapper.scala`, "Why not conneg"). Fragment vs full page
  with `isHtmx` + `Vary: HX-Request` is documented in the htmx tutorial.
- [x] **CSRF protection**: `SharafHandler.csrf(next)` with a session-bound token, a `csrfToken` helper for templates
  (hidden input), support for HTMX/AJAX headers, constant-time comparison, `Origin`/`Referer` check as defense in depth.
  Skip non-browser bearer-token requests.
- [x] ~~**Asset fingerprinting / cache busting**~~: won't do, leave it to CDNs or nginx.
  Was: hashed asset paths (`app.3f2a.css`), a helper to produce the URLs,
  long-lived `Cache-Control` on fingerprinted files.
- [x] **i18n**: Babel example (`examples/scala-cli/i18n.sc`) and how-to.
  Was: `Messages` lookup from properties files, locale from `Accept-Language` (with override), template helper.
- [x] ~~**Dev loop**~~: won't do.
  Was: documented restart-on-change (deder watch?) and optional browser live-reload.
- [x] **Building URLs from routes**: `TypedPath` (`root / "customers" / arg[Int]("id") ? query[Q]`).
  Was: links that can't silently break when a route changes, e.g. typed path helpers
  per controller (pattern-matched routes can't be reversed).


# improve perf
- [x] static-tls: no precompressed files (Sharaf FilesHandler). Done: `files(dir, precompressed = Seq("br", "gzip"))`,
  one `readAttributes` stat instead of four. Still open: per-request buffers, up to 64 KiB in `FileSlice` (ranges)
  and 16 KiB from `InputStream.transferTo` (full files).
The client sends Accept-Encoding: br;q=1, gzip;q=0.8 and every text asset has .br/.gz siblings, but FilesHandler sends the plain file: 1242 KiB per 20-request rotation instead of 318 KiB (3.9x). Requesting the siblings directly (upper bound, scripts/static-precompressed.lua): 39k -> 73k rps, 101 -> 54µs/req. Remaining cost: TLS 65% (AES-GCM 21% self), GC 23%. Also per request: four stat calls (exists, isRegularFile, size, getLastModifiedTime; one readAttributes would do) and a new 64 KiB buffer (FilesHandler.scala:231).
