package ba.sake.sharaf

import ba.sake.sharaf.routing.Path

class RequestDecodingTest extends munit.FunSuite {

  test("splits a request path into decoded segments") {
    val cases = Seq(
      "" -> Path(),
      "/" -> Path(),
      "///" -> Path(),
      "/pipeline" -> Path("pipeline"),
      "pipeline" -> Path("pipeline"),
      "/api/v1/items/42/" -> Path("api", "v1", "items", "42"),
      "//a//b" -> Path("", "a", "", "b"),
      "/a%20b/c%2Fd" -> Path("a b", "c/d"),
      "/a+b" -> Path("a+b")
    )
    cases.foreach { (raw, expected) =>
      val decoded = RequestDecoding.path(raw)
      assertEquals(decoded, expected, raw)
      assertEquals(decoded.hashCode, expected.hashCode, raw)
    }
  }

  test("decoded paths match route patterns") {
    val matched = RequestDecoding.path("/hello/world") match {
      case Path("hello", name) => name
      case _                   => fail("no match")
    }
    assertEquals(matched, "world")
  }
}
