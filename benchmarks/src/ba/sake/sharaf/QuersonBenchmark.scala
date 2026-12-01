package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

import ba.sake.querson.{QueryStringData, QueryStringMap, QueryStringRW, parseQSMap, parseQueryStringMap}

case class QuersonPage(number: Int, size: Int) derives QueryStringRW
case class NestedQuery(search: String, p: QuersonPage) derives QueryStringRW
case class RepeatedQuery(a: Seq[String]) derives QueryStringRW

/** Measures Querson on decoded query maps: `ast` builds the intermediate tree, `parse` reads it into a case class.
  * Shapes are flat keys, dotted and bracketed nesting, indexed (`a[1]`, `a[0]`) and empty-bracket (`a[]`) sequences.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class QuersonBenchmark {

  @Param(Array("flat", "nested_dot", "nested_bracket", "indexed", "repeated"))
  var shape: String = ""

  private var query: QueryStringMap = Map.empty
  private var read: QueryStringMap => AnyRef = null

  @Setup def prepare(): Unit = shape match {
    case "flat" =>
      query = Map("a" -> Seq("13"), "b" -> Seq("42"))
      read = _.parseQueryStringMap[SumQuery]
    case "nested_dot" =>
      query = Map("search" -> Seq("text"), "p.number" -> Seq("3"), "p.size" -> Seq("50"))
      read = _.parseQueryStringMap[NestedQuery]
    case "nested_bracket" =>
      query = Map("search" -> Seq("other"), "p[number]" -> Seq("4"), "p[size]" -> Seq("20"))
      read = _.parseQueryStringMap[NestedQuery]
    case "indexed" =>
      query = Map("a[1]" -> Seq("one"), "a[0]" -> Seq("zero"))
      read = _.parseQueryStringMap[RepeatedQuery]
    case _ =>
      query = Map("a[]" -> Seq("abc", "def"))
      read = _.parseQueryStringMap[RepeatedQuery]
  }

  @Benchmark def ast(): QueryStringData = parseQSMap(query)

  @Benchmark def parse(): AnyRef = read(query)
}
