package ba.sake.sharaf

import java.util.concurrent.TimeUnit

import microbench.*

import ba.sake.sharaf.brotli.{Brotli, BrotliSettings}
import ba.sake.sharaf.handlers.CompressionHandler
import ba.sake.sharaf.routing.Path

/** Compares brotli and gzip through CompressionHandler, for the same JSON responses as GzipBenchmark. */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
class BrotliBenchmark {

  // 8 ≈ 1 KB; 25/50 = HttpArena json-comp sizes; 512 ≈ 64 KB
  @Param(Array("8", "25", "50", "512"))
  var items: Int = 0

  // gzip-1, gzip-6, br-1, br-4 (BrotliSettings.default), br-5
  @Param(Array("gzip-1", "gzip-6", "br-1", "br-4", "br-5"))
  var encoding: String = ""

  private val sink = new CountingSink
  private var handler: SharafHandler = null
  private var context: RequestContext = null

  @Setup def prepare(): Unit = {
    val payload = BenchSupport.jsonItems(items)
    val app: SharafHandler = _ => Response.withBody(payload).settingHeader("Content-Type", "application/json")
    val (coding, level) = encoding.split('-') match {
      case Array(coding, level) => (coding, level.toInt)
      case _                    => throw IllegalArgumentException(s"Unknown encoding $encoding")
    }
    val encoder =
      if coding == "br" then Brotli.encoder(BrotliSettings.default.withQuality(level))
      else ContentEncoder.gzip(level = level)
    handler = CompressionHandler(CompressionSettings.default.withEncoders(encoder), app)
    val request = BenchRequest(Map(HttpString("Accept-Encoding") -> Seq(coding)), Array.emptyByteArray)
    context = RequestContext((method = HttpMethod.GET, path = Path("json")), request)
  }

  /** Handle, then write the compressed body. */
  @Benchmark def compress(): Long = {
    sink.count = 0
    BenchSupport.writeBody(handler.handle(context), sink)
    sink.count
  }
}
