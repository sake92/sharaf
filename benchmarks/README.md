# Sharaf benchmarks

The JMH-style benchmarks in `src/` measure hot paths in Sharaf core and the Potateh adapter on the JVM and Scala
Native, with [SMH](https://github.com/WojciechMazur/scala-microbench-harness) through Deder's `microbench` plugin.
Inputs and outputs are in memory, so they measure CPU cost, not socket I/O. Run them from the repository root.

| Module | Platform |
|---|---|
| `benchmarks-jvm` | JVM |
| `benchmarks-native` | Scala Native, full LTO release build, multithreaded |

```sh
deder exec -m benchmarks-jvm -t microbenchList
deder exec -m benchmarks-jvm -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'GzipBenchmark'
deder exec -m benchmarks-native -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'GzipBenchmark'
```

Arguments after `--` are JMH options on both platforms, including `-p shape=text,bytes` and
`-rf json -rff results.json`. Every benchmark reports average time in ns/op.

| Benchmark | Measures |
| --- | --- |
| `BodyReadBenchmark` | `Request.bodyString` on a body stream that, like Potateh 0.6.0's, does not override `readAllBytes`. |
| `BrotliBenchmark` | JVM only: `CompressionHandler` with brotli (qualities 1, 4, 5) and gzip (levels 1, 6) on the same JSON as `GzipBenchmark`. |
| `GzipBenchmark` | `GzipHandler` at level 3, compared with the uncompressed response and with deflating on a reused `Deflater`. |
| `HeaderUpdatesBenchmark` | Resolving a response's header updates against its body's default headers. |
| `QueryParseBenchmark` | Parsing a flat query map into a case class, and detecting urlencoded form Content-Types. |
| `QuersonBenchmark` | Querson's intermediate tree (`ast`) and full case-class parsing (`parse`) for flat, nested, indexed and repeated keys. |
| `RequestDecodingBenchmark` | Request-path decoding into route segments. |
| `UrlQueryBenchmark` | Decoding a raw query string: plain, percent-escaped, repeated and empty values. |
| `ToResponseBenchmark` | Sharaf-to-Potateh response conversion; `toResponseAndWrite` also writes the head and body. |

Every source in `src/` must compile on both platforms; JVM-only benchmarks, such as `BrotliBenchmark`, live in
`src-jvm/`. SMH needs benchmark methods to return a concrete type (`AnyRef`, not
`Any`) and benchmark classes to be top-level and not `private`. Benchmarks of `private[sharaf]` or
`private[potateh]` code live in those packages.

SMH has no profilers (`-prof`), so there are no allocation numbers. For bytes per operation on the JVM, profile a
benchmark with an external tool such as async-profiler in allocation mode. On Native, `java.util.zip` is Scala
Native's own implementation over zlib, so Gzip numbers there are not a like-for-like comparison with the JDK.

## Results and regressions

Past results live in [`results/`](results/).

Reference run at `6f4d0bf` on an Apple M1 Pro (macOS 27.2): JDK 21.0.13, Scala Native 0.5.13; 1 fork, 3×1 s warmup,
5×1 s measurement. Average time per operation, selected rows:

| Benchmark | JVM | Native | Native / JVM |
|---|---:|---:|---:|
| `QuersonBenchmark.parse`, `nested_dot` | 1.53 µs | 2.92 µs | 1.9× |
| `UrlQueryBenchmark.query`, `a=hello%20world&b=x%2By` | 246 ns | 812 ns | 3.3× |
| `RequestDecodingBenchmark.path`, `/api/v1/items/42` | 108 ns | 107 ns | 1.0× |
| `HeaderUpdatesBenchmark.resolve`, `json_with_headers` | 95 ns | 136 ns | 1.4× |
| `ToResponseBenchmark.toResponse`, `text_1k` | 356 ns | 3.96 µs | 11× |
| `GzipBenchmark.deflateOnly`, 512 items | 119 µs | 184 µs | 1.5× |
| `GzipBenchmark.uncompressed`, 512 items | 3.2 µs | 346 µs | 108× |
| `BodyReadBenchmark.bodyString`, 4096 B | 0.32 µs | 11.4 µs | 35× |

Parsing and header handling on Native are usually 1.5–3.5× slower than on the JVM. The large gaps are in turning
strings into bytes and back: writing a `String` body (`uncompressed`, `text_1k`) and reading a body into a `String`.
Those are the first places to look for Native wins.

Single-fork JVM rows can be bimodal: `ToResponseBenchmark.toResponseAndWrite` for `bytes` and `set_cookie` measured
474 ns and 1.32 µs here, but 160 ns and 332 ns in a separate run. Use `-f 2` or more when comparing those.

To check a change for regressions, benchmark it against a base commit on the same machine (the platform defaults
to `jvm`; the base commit must already contain these benchmark modules):

```sh
scala-cli scripts/bench.scala -- compare main
scala-cli scripts/bench.scala -- compare main --platform native 'ToResponseBenchmark'
```
