package ba.sake.sharaf

class HeaderUpdatesTest extends munit.FunSuite {
  test("resolution keeps repeated values in order and preserves removals of engine headers") {
    val bodyHeaders = Seq(HttpString("Content-Type") -> Seq("text/plain"), HttpString("X-Values") -> Seq("old"))
    val updates = HeaderUpdates(Seq.empty)
      .setting(HttpString("x-values"), Seq("first", "second"))
      .setting(HttpString("content-type"), Seq.empty)
      .removing(HttpString("X-Engine"))
      .setting(HttpString("X-Restored"), "old")
      .removing(HttpString("x-restored"))
      .setting(HttpString("X-RESTORED"), "final")
    assertEquals(
      updates.resolve(bodyHeaders).toSet,
      Set(
        HeaderUpdate.Set(HttpString("X-Values"), Seq("first", "second")),
        HeaderUpdate.Remove(HttpString("Content-Type")),
        HeaderUpdate.Remove(HttpString("X-Engine")),
        HeaderUpdate.Set(HttpString("X-Restored"), Seq("final"))
      )
    )
  }

  test("resolution keeps names in first-appearance order with the last update's name and values") {
    val bodyHeaders = Seq(HttpString("Content-Type") -> Seq("text/plain"), HttpString("X-Empty") -> Seq.empty)
    val updates = (1 to 6)
      .foldLeft(HeaderUpdates(Seq.empty))((u, i) => u.setting(HttpString(s"X-H$i"), s"$i"))
      .setting(HttpString("content-type"), "application/json")
      .setting(HttpString("x-h2"), Seq("a", "b"))
      .removing(HttpString("X-H4"))
    assertEquals(
      updates.resolve(bodyHeaders),
      Seq(
        HeaderUpdate.Set(HttpString("content-type"), Seq("application/json")),
        HeaderUpdate.Remove(HttpString("X-Empty")),
        HeaderUpdate.Set(HttpString("X-H1"), Seq("1")),
        HeaderUpdate.Set(HttpString("x-h2"), Seq("a", "b")),
        HeaderUpdate.Set(HttpString("X-H3"), Seq("3")),
        HeaderUpdate.Remove(HttpString("X-H4")),
        HeaderUpdate.Set(HttpString("X-H5"), Seq("5")),
        HeaderUpdate.Set(HttpString("X-H6"), Seq("6"))
      )
    )
    // Equal HttpStrings compare case-insensitively, so check the casing that adapters will send.
    assertEquals(updates.resolve(bodyHeaders).head.asInstanceOf[HeaderUpdate.Set].name.toString, "content-type")
    assertEquals(HeaderUpdates(Seq.empty).resolve(Seq.empty), Seq.empty)
  }
}
