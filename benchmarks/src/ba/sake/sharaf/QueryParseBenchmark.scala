package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

import ba.sake.querson.{QueryStringMap, QueryStringRW, parseQueryStringMap}

case class SumQuery(a: Long, b: Long) derives QueryStringRW

/** Measures per-request query and form detection: parsing a flat query string into a case class, and checking a
  * Content-Type for urlencoded forms.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class QueryParseBenchmark {

  @Param(Array("1,2", "13742,987654321"))
  var values: String = ""

  @Param(Array("application/x-www-form-urlencoded;charset=UTF-8", "text/plain"))
  var contentType: String = ""

  private var query: QueryStringMap = Map.empty

  @Setup def prepare(): Unit = {
    val Array(a, b) = values.split(',')
    query = Map("a" -> Seq(a), "b" -> Seq(b))
  }

  @Benchmark def parseSumQuery(): SumQuery = query.parseQueryStringMap[SumQuery]

  @Benchmark def isForm(): Boolean = UrlEncoded.isForm(contentType)
}
