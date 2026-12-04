package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

/** Measures per-request form detection: checking a Content-Type for urlencoded forms. */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class FormContentTypeBenchmark {

  @Param(Array("application/x-www-form-urlencoded;charset=UTF-8", "text/plain"))
  var contentType: String = ""

  @Benchmark def isForm(): Boolean = UrlEncoded.isForm(contentType)
}
