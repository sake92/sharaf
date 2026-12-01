# JMH benchmarks

JVM microbenchmarks for hot paths in Sharaf core and the Potateh adapter, using the Deder JMH plugin. Inputs and outputs are in memory, so they measure CPU and allocation cost, not socket I/O. For Scala Native parsing, use the [Native benchmarks](../native/README.md).

| Benchmark | Measures |
| --- | --- |
| `GzipBenchmark` | `GzipHandler` at level 3, compared with the uncompressed response and with deflating on a reused `Deflater`. |
| `BodyReadBenchmark` | `Request.bodyString` on a body stream that, like Potateh 0.6.0's, does not override `readAllBytes`. |
| `RequestDecodingBenchmark` | Request-path decoding into route segments. |
| `HeaderUpdatesBenchmark` | Resolving a response's header updates against its body's default headers. |
| `QueryParseBenchmark` | Parsing a flat query string into a case class, and detecting urlencoded form Content-Types. |
| `ToResponseBenchmark` | Sharaf-to-Potateh response conversion; `toResponseAndWrite` also writes the head and body. |

From the repository root, list the benchmarks, then run one with the GC profiler to measure time and bytes allocated per operation:

```sh
deder exec -t jmhList -m jmh-benchmarks
deder exec -t jmhRun -m jmh-benchmarks -- -bm avgt -tu ns -wi 3 -i 5 -w 1s -r 1s -f 2 -prof gc '.*GzipBenchmark.*'
```

Replace the pattern to select other benchmarks. Compare `ns/op` and `gc.alloc.rate.norm` (bytes per operation) before and after a change, with the same JDK on the same machine. Native zlib memory does not appear in `gc.alloc.rate.norm`.
