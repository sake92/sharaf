package ba.sake.sharaf.potateh

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.TimeUnit

import microbench.*

import ba.sake.potateh.PotatehWire
import ba.sake.sharaf.*

/** Measures Sharaf-to-Potateh response conversion. `toResponse` stops at the Potateh response; `toResponseAndWrite`
  * also writes the head and body as a Potateh connection would, which includes any body encoding that conversion
  * defers. It is in this package because `PotatehConversions` is `private[potateh]`.
  */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class ToResponseBenchmark {

  @Param(Array("text", "text_1k", "json_with_headers", "bytes", "set_cookie"))
  var shape: String = ""

  private var response: Response[?] = null
  private val output = new ByteArrayOutputStream(4096)
  private val wire = new PotatehWire

  @Setup def prepare(): Unit =
    response = shape match {
      case "text"    => Response.withBody("Hello, World!")
      case "text_1k" => Response.withBody("abcdefghij" * 100 + "čćžšđ" * 5)
      case "bytes"   => Response.withBody("Hello, World!".getBytes(UTF_8))
      case "set_cookie" =>
        Response.withBody("Hello, World!").settingCookie(Cookie("session", "abc-123").withPath(Some("/")))
      case _ =>
        Response
          .withBody("""{"ok":true}""")
          .settingHeader("Content-Type", "application/json")
          .settingHeader("Cache-Control", "no-cache")
          .settingHeader("Content-Length", "11")
          .settingHeader("X-Request-Id", "abc-123")
    }

  @Benchmark def toResponse(): ba.sake.potateh.Response = PotatehConversions.toResponse(response, "GET")

  @Benchmark def toResponseAndWrite(): Int = {
    output.reset()
    wire.write(PotatehConversions.toResponse(response, "GET"), "GET", output)
    output.size()
  }
}
