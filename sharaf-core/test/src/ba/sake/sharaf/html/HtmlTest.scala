/*
 * Copyright (C) from 2022 The Play Framework Contributors <https://github.com/playframework>, 2011-2021 Lightbend Inc. <https://www.lightbend.com>
 *
 * Adapted from Twirl's api tests (https://github.com/playframework/twirl, Apache License 2.0).
 * Modified for Sharaf: ported to munit, trimmed to HTML and XML, custom format coverage added.
 */

package ba.sake.sharaf.html

import scala.collection.immutable

class HtmlTest extends munit.FunSuite {

  test("null text is empty") {
    val text: String = null
    assertEquals(Html(text).body, "")
    assertEquals(new Html(text).body, "")
    assertEquals(Xml(text).body, "")
    assertEquals(new Xml(text).body, "")
  }

  test("HtmlFormat escapes special characters") {
    assertEquals(HtmlFormat.escape("foo < bar & baz >").body, "foo &lt; bar &amp; baz &gt;")
    assertEquals(HtmlFormat.escape("'single quotes'").body, "&#x27;single quotes&#x27;")
    assertEquals(HtmlFormat.escape("\"double quotes\"").body, "&quot;double quotes&quot;")
  }

  test("HtmlFormat keeps non-ASCII characters") {
    assertEquals(HtmlFormat.escape("こんにちは").body, "こんにちは")
  }

  test("XmlFormat escapes special characters and drops forbidden control characters") {
    assertEquals(
      XmlFormat.escape("""<a b="c" d='e'>&</a>""").body,
      "&lt;a b=&quot;c&quot; d=&apos;e&apos;&gt;&amp;&lt;/a&gt;"
    )
    assertEquals(XmlFormat.escape("a\u0000b\u0007c").body, "abc")
    assertEquals(XmlFormat.escape("a\tb\nc\rd").body, "a\tb\nc\rd")
  }

  test("contents with the same body but different types are not equal") {
    assertNotEquals[Any, Any](Html("hello"), Xml("hello"))
  }

  test("contents with different bodies are not equal") {
    assertNotEquals(
      HtmlFormat.fill(immutable.Seq(Html("foo"), Html("bar"))),
      HtmlFormat.fill(immutable.Seq(Html("fizz"), Html("buzz")))
    )
    assertNotEquals(HtmlFormat.fill(immutable.Seq(Html("foo"), Html("bar"))), Html("fizzbuzz"))
    assertNotEquals(
      XmlFormat.fill(immutable.Seq(Xml("foo"), Xml("bar"))),
      XmlFormat.fill(immutable.Seq(Xml("fizz"), Xml("buzz")))
    )
    assertNotEquals(XmlFormat.fill(immutable.Seq(Xml("foo"), Xml("bar"))), Xml("fizzbuzz"))
    assertNotEquals(Html("hello"), Html("boom"))
    assertNotEquals(Xml("hello"), Xml("boom"))
  }

  test("contents with the same body and type are equal") {
    assertEquals(
      HtmlFormat.fill(immutable.Seq(Html("foo"), Html("bar"))),
      HtmlFormat.fill(immutable.Seq(Html("foo"), Html("bar")))
    )
    assertEquals(HtmlFormat.fill(immutable.Seq(Html("foo"), Html("bar"))), Html("foobar"))
    assertEquals(XmlFormat.fill(immutable.Seq(Xml("foo"), Xml("bar"))), Xml("foobar"))
    assertEquals(Html("hello"), Html("hello"))
    assertEquals(Xml("hello"), Xml("hello"))
    assertEquals(Html("hello").hashCode, Html("hello").hashCode)
  }

  test("interpolation leaves string parts untouched") {
    assertEquals(html"<p>".body, "<p>")
  }

  test("interpolation escapes arguments") {
    val arg = "<"
    assertEquals(html"<p>$arg</p>".body, "<p>&lt;</p>")
    assertEquals(xml"<p>$arg</p>".body, "<p>&lt;</p>")
  }

  test("interpolation leaves nested content untouched") {
    val p = html"<p></p>"
    assertEquals(html"<div>$p</div>".body, "<div><p></p></div>")
    val item = xml"<item/>"
    assertEquals(xml"<items>$item</items>".body, "<items><item/></items>")
  }

  test("interpolation displays options, collections, arrays and other values") {
    val nothing: String = null
    assertEquals(html"${Some("a")} $None ${()} $nothing".body, "a   ")
    assertEquals(html"${Seq("a", "<")}".body, "a&lt;")
    assertEquals(html"${List(html"<b>", html"</b>")}".body, "<b></b>")
    assertEquals(html"${Iterator("a", "b")}".body, "ab")
    assertEquals(html"${Array("a", "b")}".body, "ab")
    assertEquals(html"${1} ${true} ${Some(Some(2.5))}".body, "1 true 2.5")
  }

  test("content types") {
    assertEquals(html"".contentType, "text/html")
    assertEquals(xml"".contentType, "application/xml")
  }

  test("custom formats can define their own interpolator") {
    import HtmlTest.*
    val name = "O'Neil"
    val script = js"var name = '$name';"
    assertEquals(script.body, "var name = 'O\\'Neil';")
    assertEquals(script.contentType, "text/javascript")
  }
}

object HtmlTest {

  class JavaScript(elements: immutable.Seq[JavaScript], text: String)
      extends BufferedContent[JavaScript](elements, text) {
    def contentType: String = "text/javascript"
  }

  object JavaScriptFormat extends Format[JavaScript] {
    def raw(text: String): JavaScript = JavaScript(Nil, text)
    def escape(text: String): JavaScript = JavaScript(Nil, text.replace("\\", "\\\\").replace("'", "\\'"))
    val empty: JavaScript = raw("")
    def fill(elements: immutable.Seq[JavaScript]): JavaScript = JavaScript(elements, "")
  }

  extension (sc: StringContext) def js(args: Any*): JavaScript = JavaScriptFormat.interpolate(sc, args)
}
