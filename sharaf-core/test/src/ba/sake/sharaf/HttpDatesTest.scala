package ba.sake.sharaf

import java.time.Instant

class HttpDatesTest extends munit.FunSuite {

  test("formats IMF-fixdate with zero-padded day and time") {
    assertEquals(HttpDates.format(Instant.parse("2026-12-02T04:05:06.789Z")), "Wed, 02 Dec 2026 04:05:06 GMT")
    assertEquals(HttpDates.format(Instant.parse("1994-11-06T08:49:37Z")), "Sun, 06 Nov 1994 08:49:37 GMT")
    assertEquals(HttpDates.format(Instant.EPOCH), "Thu, 01 Jan 1970 00:00:00 GMT")
    assertEquals(HttpDates.format(Instant.parse("2030-03-31T23:59:59Z")), "Sun, 31 Mar 2030 23:59:59 GMT")
  }

  test("parses IMF-fixdate and the single-digit days older versions sent") {
    val expected = Some(Instant.parse("2026-12-02T14:09:19Z"))
    assertEquals(HttpDates.parse("Wed, 02 Dec 2026 14:09:19 GMT"), expected)
    assertEquals(HttpDates.parse("Wed, 2 Dec 2026 14:09:19 GMT"), expected)
    assertEquals(HttpDates.parse("2 Dec 2026 14:09:19 GMT"), expected)
    assertEquals(HttpDates.parse(HttpDates.format(Instant.EPOCH)), Some(Instant.EPOCH))
    assertEquals(HttpDates.parse("garbage"), None)
    assertEquals(HttpDates.parse("Thu, 02 Dec 2026 14:09:19 GMT"), None) // wrong day name
    assertEquals(HttpDates.parse("Wed, 31 Feb 2026 14:09:19 GMT"), None)
    assertEquals(HttpDates.parse("Wed, 02 Foo 2026 14:09:19 GMT"), None)
    assertEquals(HttpDates.parse("Wed, 02 Dec 2026 24:09:19 GMT"), None)
  }
}
