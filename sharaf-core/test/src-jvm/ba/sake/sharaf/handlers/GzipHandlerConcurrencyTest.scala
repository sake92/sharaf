package ba.sake.sharaf.handlers

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, InputStream, OutputStream}
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.{Callable, Executors, TimeUnit}
import java.util.zip.GZIPInputStream

import ba.sake.querson.QueryStringMap
import ba.sake.sharaf.*
import ba.sake.sharaf.routing.Path

class GzipHandlerConcurrencyTest extends munit.FunSuite {

  private final class TestRequest(body: String) extends Request {
    def headers: Map[HttpString, Seq[String]] = Map(HttpString("Accept-Encoding") -> Seq("gzip"))
    def rawPath: String = "/"
    def queryParamsRaw: QueryStringMap = Map.empty
    override def bodyInputStream: InputStream = new ByteArrayInputStream(body.getBytes(UTF_8))
  }

  private def writeBody[T](response: Response[T], output: OutputStream): Unit =
    response.body.foreach(value => response.rw.write(value, output))

  test("concurrent responses through one GzipHandler share the encoder pool correctly") {
    // The application echoes the request body, so each response has a distinct payload.
    val app: SharafHandler = context =>
      Response.withBody(context.request.bodyString).settingHeader("Content-Type", "text/plain")
    val handler = GzipHandler(GzipSettings.default.withLevel(3).withBufferSize(256), app)
    val executor = Executors.newFixedThreadPool(16)
    try {
      val tasks = (0 until 16).map { worker =>
        new Callable[Int] {
          def call(): Int = {
            var checked = 0
            for i <- 0 until 200 do {
              val body = s"worker $worker response $i " * (1 + (worker * 31 + i) % 400)
              val context = RequestContext((method = HttpMethod.POST, path = Path("echo")), TestRequest(body))
              val response = handler.handle(context)
              val output = new ByteArrayOutputStream()
              writeBody(response, output)
              val decoded = new String(new GZIPInputStream(new ByteArrayInputStream(output.toByteArray)).readAllBytes(), UTF_8)
              assertEquals(decoded, body)
              checked += 1
            }
            checked
          }
        }
      }
      val results = executor.invokeAll(java.util.List.of(tasks*))
      assertEquals(results.toArray.map(_.asInstanceOf[java.util.concurrent.Future[Int]].get()).sum, 16 * 200)
    } finally {
      executor.shutdownNow()
      executor.awaitTermination(10, TimeUnit.SECONDS)
    }
  }
}
