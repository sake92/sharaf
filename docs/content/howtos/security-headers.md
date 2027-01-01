---
layout: howto.html
title: Security headers
description: Sharaf How To security response headers
---

# {{ page.title }}

Wrap your handler with `SharafHandler.securityHeaders` to add browser security headers to every response:

```scala
import ba.sake.sharaf.*

val handler = SharafHandler.securityHeaders(
  SharafHandler.exceptions(SharafHandler.routes(routes))
)
```

Put it outside the exception handler so error pages get the headers too.

`SecurityHeadersSettings.default` sends:

| Header | Value |
| --- | --- |
| `Content-Security-Policy` | `default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'` |
| `Strict-Transport-Security` | `max-age=31536000` |
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Referrer-Policy` | `strict-origin-when-cross-origin` |
| `Cross-Origin-Opener-Policy` | `same-origin` |

`Permissions-Policy` is not sent unless you set it. Browsers ignore `Strict-Transport-Security` on plain HTTP, so it
is harmless during local development.

## Change the defaults

Every header has a `with...` method. Pass `Some(value)` to set it, or `None` to stop sending it:

```scala
val settings = SecurityHeadersSettings.default
  .withContentSecurityPolicy(Some("default-src 'self'; script-src 'self' https://unpkg.com"))
  .withStrictTransportSecurity(Some("max-age=63072000; includeSubDomains"))
  .withPermissionsPolicy(Some("camera=(), microphone=(), geolocation=()"))

val handler = SharafHandler.securityHeaders(SharafHandler.exceptions(SharafHandler.routes(routes)), settings)
```

The default Content Security Policy blocks inline scripts and styles, and scripts from a CDN. Serve scripts from
your own origin, or list the CDN in `script-src` as above. htmx 4 works with the
default `style-src`. htmx 2 adds an inline `<style>` for its request indicators: set `htmx.config.includeIndicatorStyles = false` (for example with
`<meta name="htmx-config" content='{"includeIndicatorStyles":false}'>`) and style `.htmx-indicator` yourself, or
allow it with `htmx.config.inlineStyleNonce`.

## Override a header in one route

The handler never replaces a header that the response already sets or removes. A route sets its own value as usual:

```scala
case GET -> Path("embed") =>
  Response
    .withBody(EmbedPage())
    .settingHeader("Content-Security-Policy", "default-src 'self'; frame-ancestors https://partner.example")
    .settingHeader("X-Frame-Options", Seq.empty) // removes it for this response
```
