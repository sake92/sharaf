---
layout: howto.html
title: Response Compression
description: Sharaf How To Response Compression
---

# {{ page.title }}

Response compression is opt-in. Wrap the application handler with `SharafHandler.gzip`, or with
`SharafHandler.compression` to offer [several encodings](#brotli):

```scala
val handler = SharafHandler.exceptions(
  SharafHandler.gzip(SharafHandler.routes(routes)),
  ExceptionMapper.default
)
```

By default, Sharaf compresses eligible text, JSON, XML, JavaScript, and SVG responses when the request accepts gzip.
Use `withCompressibleMediaTypes` to replace that exact media-type set. Sharaf preserves `Vary: Accept-Encoding`, skips
responses that are already encoded or marked `no-transform`, and does not compress server-sent events.

Compression streams directly into the response body, so its compressed length is not known in advance. HTTP/1.1
servers can use chunked transfer encoding for those responses.

The default gzip level is 6. Applications that prefer lower CPU use over smaller responses can select another level:

```scala
val settings = GzipSettings.default.withLevel(1)
val handler = SharafHandler.gzip(SharafHandler.exceptions(SharafHandler.routes(routes)), settings)
```

## Brotli

Brotli (`br`) usually makes text and JSON responses noticeably smaller than gzip does: about 25–50% smaller than gzip
level 6 on JSON responses of 1–80 KB at brotli's quality 4. On the JVM it is available from the optional
`sharaf-brotli` module, which uses [brotli4j](https://github.com/hyperxpro/Brotli4j)'s native encoder.

`SharafHandler.compression` takes several encoders in preference order. It uses the one with the highest
`Accept-Encoding` quality, and the first one listed on a tie, so this prefers brotli and falls back to gzip for
clients that do not accept it:

```scala
import ba.sake.sharaf.brotli.Brotli

val settings = CompressionSettings.default.withEncoders(Brotli.encoder(), ContentEncoder.gzip())
val handler = SharafHandler.compression(SharafHandler.exceptions(SharafHandler.routes(routes)), settings)
```

The default quality is 4. In `BrotliBenchmark` on JSON, it costs about as much CPU as gzip level 6 at 8 KB and half
as much at 80 KB. Small responses cost more: about 1.6–2× gzip level 6 at 1–4 KB, because brotli's native encoder
state cannot be reused, so each response creates its own. Quality 1 costs about as much as gzip level 1. Higher
qualities compress better but slow down quickly; 11, brotli's own default, is meant for files compressed ahead of time,
not for every response:

```scala
import ba.sake.sharaf.brotli.{Brotli, BrotliSettings}

val brotli = Brotli.encoder(BrotliSettings.default.withQuality(5))
```

brotli4j selects its native library through Maven profiles for the operating system and architecture of the machine
that builds the application. When you build on one platform and run on another, for example a fat JAR built on macOS
and deployed to Linux, add the native artifact for the target platform as well, such as
`com.aayushatharva.brotli4j:native-linux-x86_64` or `native-linux-aarch64`, in the same version as `brotli4j`.
`Brotli.encoder()` fails when no native library loads; check `Brotli.isAvailable` to fall back to gzip instead:

```scala
val encoders =
  if Brotli.isAvailable then Seq(Brotli.encoder(), ContentEncoder.gzip())
  else Seq(ContentEncoder.gzip())
val settings = CompressionSettings.default.withEncoders(encoders*)
```

Brotli is not available on Scala Native.

## Precompressed static files

Static files do not need to be compressed on every request. Compress them once at build time, at the highest quality
(for example `brotli -q 11 app.js` and `gzip -9 -k app.js`), and let `SharafHandler.files` serve the compressed
siblings:

```scala
val handler = SharafHandler.files(Paths.get("public"), precompressed = Seq("br", "gzip"))
```

For `app.js`, the handler serves `app.js.br` or `app.js.gz` when the request accepts that encoding, choosing by
`Accept-Encoding` quality as `SharafHandler.compression` does. Supported codings are `br` (`.br`), `gzip` (`.gz`) and
`zstd` (`.zst`). The response keeps the original's `Content-Type`, adds `Content-Encoding` and
`Vary: Accept-Encoding`, and has its own `ETag`, so caching and range requests work on the compressed file. Files
without a sibling are served as they are, and a sibling older than its file is ignored, so a stale build output never
replaces newer content. Precompressed responses already have a `Content-Encoding`, so a `compression` or `gzip` handler
around them leaves them alone.
