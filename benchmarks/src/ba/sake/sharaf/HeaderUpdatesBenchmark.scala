package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

/** Measures resolving a response's header updates against its body's default headers. It is in this package because
  * `HeaderUpdates` is `private[sharaf]`.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class HeaderUpdatesBenchmark {

  @Param(Array("default", "one_update", "json_with_headers", "removal"))
  var shape: String = ""

  private var updates: HeaderUpdates = null
  private val bodyHeaders = Seq(HttpString("Content-Type") -> Seq("text/plain; charset=utf-8"))

  @Setup def prepare(): Unit = {
    val response = shape match {
      case "default"    => Response.withBody("ok")
      case "one_update" => Response.withBody("ok").settingHeader("Cache-Control", "no-cache")
      case "removal"    => Response.withBody("ok").removingHeader("X-Content-Type-Options")
      case _ =>
        Response
          .withBody("ok")
          .settingHeader("Content-Type", "application/json")
          .settingHeader("Cache-Control", "no-cache")
          .settingHeader("Content-Length", "11")
          .settingHeader("X-Request-Id", "abc-123")
    }
    updates = response.headerUpdates
  }

  @Benchmark def resolve(): Seq[HeaderUpdate] = updates.resolve(bodyHeaders)
}
