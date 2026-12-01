package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

/** Measures request-path decoding into route segments. It is in this package because `RequestDecoding` is
  * `private[sharaf]`.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class RequestDecodingBenchmark {

  @Param(Array("/pipeline", "/baseline11", "/api/v1/items/42", "/a%20b/c"))
  var raw: String = ""

  @Benchmark def path(): Int = RequestDecoding.path(raw).segments.size
}
