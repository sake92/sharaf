package ba.sake.sharaf.htmx

import ba.sake.sharaf.{HttpString, Request}

class HtmxRequestTest extends munit.FunSuite {
  private def request(requestHeaders: (String, String)*): Request = new Request {
    def headers: Map[HttpString, Seq[String]] = requestHeaders.map((k, v) => HttpString(k) -> Seq(v)).toMap
    def rawPath: String = "/"
    def queryParamsRaw: Map[String, Seq[String]] = Map.empty
  }

  private def htmx2(requestHeaders: (String, String)*): Request =
    request(requestHeaders.appended("HX-Request" -> "true")*)

  private def htmx4(requestType: String, source: String)(requestHeaders: (String, String)*): Request =
    htmx2(requestHeaders.appendedAll(Seq("HX-Request-Type" -> requestType, "HX-Source" -> source))*)

  test("isHtmxPartial is false for requests that need the full page") {
    assert(!request().isHtmxPartial)

    assert(htmx2().isHtmxPartial)
    assert(!htmx2("HX-Boosted" -> "true").isHtmxPartial)
    assert(!htmx2("HX-History-Restore-Request" -> "true").isHtmxPartial)

    assert(htmx4("partial", "button")().isHtmxPartial)
    assert(htmx4("partial", "a")("HX-Boosted" -> "true").isHtmxPartial, "boosted link with its own hx-target")
    assert(!htmx4("full", "a")("HX-Boosted" -> "true").isHtmxPartial)
    // htmx 4 does not send HX-Request when it restores history
    assert(!request("HX-Request-Type" -> "full", "HX-History-Restore-Request" -> "true").isHtmxPartial)
  }

  test("target and trigger are ids in htmx 2 and 4") {
    val v2 = htmx2("HX-Target" -> "results", "HX-Trigger" -> "save")
    assertEquals(v2.htmxTarget, Some("results"))
    assertEquals(v2.htmxTriggerId, Some("save"))

    val v4 = htmx4("partial", "button#sa%C4%8Duvaj")("HX-Target" -> "div#results")
    assertEquals(v4.htmxTarget, Some("results"))
    assertEquals(v4.htmxTriggerId, Some("sačuvaj"))

    val withoutIds = htmx4("partial", "button")("HX-Target" -> "div")
    assertEquals(withoutIds.htmxTarget, None)
    assertEquals(withoutIds.htmxTriggerId, None)
  }

  test("prompt is decoded only for htmx 4") {
    assertEquals(htmx2("HX-Prompt" -> "100%25 a+b").htmxPrompt, "100%25 a+b")
    assertEquals(htmx4("partial", "button")("HX-Prompt" -> "100%25%20a+b%20%C4%8D").htmxPrompt, "100% a+b č")
    assertEquals(htmx4("partial", "button")("HX-Prompt" -> "%zz").htmxPrompt, "%zz")
    assertEquals(request().htmxPrompt, "")
  }
}
