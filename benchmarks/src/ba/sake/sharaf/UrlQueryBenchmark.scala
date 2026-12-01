package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

import ba.sake.querson.QueryStringMap

/** Measures decoding a raw URL query string into a [[QueryStringMap]]: plain, percent-escaped, repeated and empty
  * values.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class UrlQueryBenchmark {

  @Param(Array("a=13&b=42", "a=hello%20world&b=x%2By", "a=caf%C3%A9&b=two+words", "a=1&a=2&b=3", "a=&b="))
  var raw: String = ""

  @Benchmark def query(): QueryStringMap = UrlEncoded.query(raw)
}
