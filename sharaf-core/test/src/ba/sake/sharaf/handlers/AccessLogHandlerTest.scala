package ba.sake.sharaf.handlers

import scribe.format.Formatter
import scribe.writer.CacheWriter
import ba.sake.querson.QueryStringMap
import ba.sake.sharaf.*
import ba.sake.sharaf.routing.Path

class AccessLogHandlerTest extends munit.FunSuite {

  private final class TestRequest(requestId: Option[String]) extends Request {
    def headers: Map[HttpString, Seq[String]] = requestId.map(id => RequestId.Header -> Seq(id)).toMap
    def rawPath: String = "/customers"
    def queryParamsRaw: QueryStringMap = Map.empty
  }

  private val cache = CacheWriter()

  override def beforeAll(): Unit =
    scribe
      .Logger(AccessLogHandler.LoggerName)
      .orphan()
      .clearHandlers()
      .withHandler(formatter = Formatter.simple, writer = cache)
      .replace()

  override def beforeEach(context: BeforeEach): Unit = cache.clear()

  /** The response's X-Request-Id, the ID the route saw, and the logged lines. */
  private def respond(
      incomingId: Option[String] = None,
      app: SharafHandler = _ => Response.withBody("body")
  ): (header: Option[String], seenByRoute: Option[String], lines: List[String]) = {
    var seen = Option.empty[String]
    val response = SharafHandler
      .accessLog { context =>
        seen = RequestId.current
        app.handle(context)
      }
      .handle(RequestContext((method = HttpMethod.GET, path = Path("customers")), TestRequest(incomingId)))
    val bodyHeaders = response.body.toSeq.flatMap(response.rw.headers)
    val header = response.headerUpdates.effective(RequestId.Header, bodyHeaders).flatMap(_.headOption)
    (header = header, seenByRoute = seen, lines = cache.output.reverse.map(_.plainText))
  }

  test("logs method, path, status and duration, with the request ID") {
    val result = respond(incomingId = Some("abc-123"))
    assertEquals(result.lines.size, 1)
    val line = result.lines.head
    assert(line.startsWith("GET /customers 200 "), line)
    assert(line.contains("ms"), line)
    assert(line.contains("abc-123"), s"MDC request ID missing from: $line")
  }

  test("a safe incoming X-Request-Id is used, visible to the route and echoed back") {
    val result = respond(incomingId = Some("abc-123"))
    assertEquals(result.seenByRoute, Some("abc-123"))
    assertEquals(result.header, Some("abc-123"))
  }

  test("without an incoming ID, one is generated") {
    val result = respond()
    val id = result.header.getOrElse(fail("no X-Request-Id"))
    assert(id.matches("[0-9a-f]{16}"), id)
    assertEquals(result.seenByRoute, Some(id))
    assertNotEquals(respond().header, Some(id))
  }

  test("an unsafe incoming ID is replaced") {
    val forged = respond(incomingId = Some("x\nGET /admin 200 1ms"))
    assert(forged.header.exists(_.matches("[0-9a-f]{16}")), forged.header)
    assert(respond(incomingId = Some("a" * 129)).header.exists(_.length == 16))
  }

  test("the request ID is only set while the request is handled") {
    respond()
    assertEquals(RequestId.current, None)
  }

  test("a route's own X-Request-Id header is kept") {
    val result = respond(app = _ => Response.withBody("body").settingHeader(RequestId.Header, "mine"))
    assertEquals(result.header, Some("mine"))
  }

  test("a failing request is logged and the error rethrown") {
    intercept[IllegalStateException](respond(app = _ => throw IllegalStateException("boom")))
    assert(cache.output.head.plainText.startsWith("GET /customers failed with IllegalStateException in "))
  }
}
