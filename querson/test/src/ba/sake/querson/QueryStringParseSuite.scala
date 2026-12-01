package ba.sake.querson

import java.net.URI
import java.util.UUID
import java.time.*

class QueryStringParseSuite extends munit.FunSuite {

  val uuid = UUID.fromString("ef42f9e9-79b9-45eb-a938-95ac75aedf87")
  val instant = Instant.parse("2007-12-03T10:15:30.00Z")
  val ldt = LocalDateTime.parse("2007-12-03T10:15:30")
  val period = Period.ofDays(1).plusMonths(4)
  val duration = Duration.ofHours(5).plusSeconds(2)

  test("flat keys preserve repeated and empty values in the query tree") {
    val input = Map("a" -> Seq("1", "2"), "é" -> Seq.empty[String], "b" -> Seq(""))
    val expected = QueryStringData.Obj(Map(
      "a" -> QueryStringData.Sequence(Seq(QueryStringData.Simple("1"), QueryStringData.Simple("2"))),
      "é" -> QueryStringData.Sequence(Seq.empty),
      "b" -> QueryStringData.Sequence(Seq(QueryStringData.Simple("")))
    ))
    assertEquals(parseQSMap(input), expected)
  }

  test("parseQueryStringMap should parse simple key/values") {
    Seq[(QueryStringMap, QuerySimple)](
      (
        Map(
          "str" -> Seq("text", "this_is_ignored"),
          "strOpt" -> Seq(""), // empty string is considered None !
          "int" -> Seq("42"),
          "uuid" -> Seq(uuid.toString),
          "url" -> Seq("http://example.com"),
          "instant" -> Seq("2007-12-03T10:15:30Z"),
          "ldt" -> Seq("2007-12-03T10:15:30"),
          "duration" -> Seq("PT5H2S"),
          "period" -> Seq("P4M1D")
        ),
        QuerySimple("text", None, 42, uuid, URI.create("http://example.com"), instant, ldt, duration, period)
      )
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QuerySimple]
      assertEquals(res, expected)
    }
  }

  test("parseQueryStringMap should parse singleton-cases enum") {
    Seq[(QueryStringMap, QueryEnum)](
      (Map("color" -> Seq("Red")), QueryEnum(Color.Red))
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QueryEnum]
      assertEquals(res, expected)
    }
  }

  test("parseQueryStringMap should parse sequence") {
    Seq[(QueryStringMap, QuerySeq)](
      (Map(), QuerySeq(Seq())),
      (Map("a" -> Seq()), QuerySeq(Seq())),
      (Map("a" -> Seq("")), QuerySeq(Seq(""))),
      (Map("a" -> Seq("a1")), QuerySeq(Seq("a1"))),
      (Map("a" -> Seq("a1", "a2")), QuerySeq(Seq("a1", "a2"))),
      (Map("a[]" -> Seq("a1", "a2")), QuerySeq(Seq("a1", "a2"))),
      (
        Map(
          "a[3]" -> Seq("a3"),
          "a" -> Seq("a0", "a00"),
          "a[]" -> Seq("a0_1", "a0_11"),
          "a[1]" -> Seq("a1")
        ),
        QuerySeq(Seq("a0", "a00", "a0_1", "a0_11", "a1", "a3")) // sorted nicely
      )
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QuerySeq]
      assertEquals(res, expected)
    }
  }

  test("parseQueryStringMap should parse sequence of sequences") {
    Seq[(QueryStringMap, QuerySeqSeq)](
      (Map(), QuerySeqSeq(Seq())),
      (Map("a" -> Seq()), QuerySeqSeq(Seq())),
      (Map("a[][]" -> Seq("")), QuerySeqSeq(Seq(Seq("")))),
      (Map("a[][0]" -> Seq("a1")), QuerySeqSeq(Seq(Seq("a1"))))
      // TODO fix
      /*(
        Map(
          "a[1][3]" -> Seq("a13"),
          "a[2][3]" -> Seq("a23"),
          "a[][5]" -> Seq("a05"),
          "a[1][1]" -> Seq("a11"),
          "a[0][2]" -> Seq("a02")
        ),
        QuerySeqSeq(
          Seq(
            List("a02", "a05"),
            List("a11", "a13"),
            List("a23")
          )
        ) // sorted nicely

      ) */
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QuerySeqSeq]
      assertEquals(res, expected)
    }
  }

  test("parseQueryStringMap should parse nested fields") {
    Seq[(QueryStringMap, QueryNested)](
      (
        Map(
          "search" -> Seq("text", "this_is_ignored"),
          "p.number" -> Seq("3"),
          "p.size" -> Seq("50")
        ),
        QueryNested("text", Page(3, 50))
      ),
      (
        Map(
          "search" -> Seq("text", "this_is_ignored"),
          "p[number]" -> Seq("3"),
          "p[size]" -> Seq("50")
        ),
        QueryNested("text", Page(3, 50))
      )
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QueryNested]
      assertEquals(res, expected)
    }
  }

  test("parseQueryStringMap should parse falling back to defaults") {
    Seq[(QueryStringMap, QueryDefaults)](
      (
        Map(),
        QueryDefaults("default", None, Seq())
      ),
      (
        Map("q" -> Seq("q1"), "opt" -> Seq("optValue"), "seq" -> Seq("seq1", "seq2")),
        QueryDefaults("q1", Some("optValue"), Seq("seq1", "seq2"))
      )
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QueryDefaults]
      assertEquals(res, expected)
    }

    Seq[(QueryStringMap, QueryNestedDefaults)](
      (
        Map(),
        QueryNestedDefaults("default", Page(0, 10))
      ),
      (
        Map("search" -> Seq("q1"), "p.number" -> Seq("3"), "p.size" -> Seq("50")),
        QueryNestedDefaults("q1", Page(3, 50))
      )
    ).foreach { case (qsMap, expected) =>
      val res = qsMap.parseQueryStringMap[QueryNestedDefaults]
      assertEquals(res, expected)
    }

  }

  test("parseQueryStringMap should fall back to defaults of generic and companion-referencing fields") {
    assertEquals(
      Map("a" -> Seq("5")).parseQueryStringMap[QueryGenericDefaults[Int]],
      QueryGenericDefaults(5, "generic", Seq.empty)
    )
    assertEquals(Map().parseQueryStringMap[QueryCompanionDefaults], QueryCompanionDefaults(25))
  }

  test("parseQueryStringMap should throw nice errors") {

    locally {
      val ex = intercept[ParsingException] { Map().parseQueryStringMap[QuerySimple] }
      assertEquals(
        ex.errors.toSet,
        Seq("str", "int", "uuid", "url", "instant", "ldt", "duration", "period")
          .map(ParseError(_, "is missing", None))
          .toSet
      )
    }

    locally {
      val ex = intercept[ParsingException] {
        Map(
          "str" -> Seq(),
          "int" -> Seq("not_an_int"),
          "uuid" -> Seq("uuidddd_NOT"),
          "url" -> Seq(":://example.com"),
          "instant" -> Seq("2007-12-03T10:15:30"), // missing Z at end
          "ldt" -> Seq("2007-12-03Hmm10:15:30"),
          "duration" -> Seq("PT5H2S_"),
          "period" -> Seq("P4_M1D")
        )
          .parseQueryStringMap[QuerySimple]
      }
      assertEquals(
        ex.errors,
        Seq(
          ParseError("str", "is missing", None),
          ParseError("int", "invalid Int", Some("not_an_int")),
          ParseError("uuid", "invalid UUID", Some("uuidddd_NOT")),
          ParseError("url", "invalid URI", Some(":://example.com")),
          ParseError("instant", "invalid Instant", Some("2007-12-03T10:15:30")),
          ParseError("ldt", "invalid LocalDateTime", Some("2007-12-03Hmm10:15:30")),
          ParseError("duration", "invalid Duration", Some("PT5H2S_")),
          ParseError("period", "invalid Period", Some("P4_M1D"))
        )
      )
    }

    locally {
      val ex = intercept[ParsingException] {
        Map("color" -> Seq("Yellow")).parseQueryStringMap[QueryEnum]
      }
      assertEquals(
        ex.errors,
        Seq(ParseError("color", "Enum value not found: 'Yellow'. Possible values: 'Red', 'Blue'", Some("Yellow")))
      )
    }

    // nested
    locally {
      val ex = intercept[ParsingException] {
        Map().parseQueryStringMap[QueryNested]
      }
      assertEquals(ex.errors, Seq(ParseError("search", "is missing", None), ParseError("p", "is missing", None)))
    }

    locally {
      val ex = intercept[ParsingException] {
        Map("p" -> Seq()).parseQueryStringMap[QueryNested]
      }
      assertEquals(
        ex.errors,
        Seq(ParseError("search", "is missing", None), ParseError("p", "should be Object but it is sequence", None))
      )
    }

    locally {
      val ex = intercept[ParsingException] {
        Map("search" -> Seq(""), "p.number" -> Seq("3a")).parseQueryStringMap[QueryNested]
      }
      assertEquals(
        ex.errors,
        Seq(ParseError("p.number", "invalid Int", Some("3a")), ParseError("p.size", "is missing", None))
      )
    }
  }

  test("parse data derived from another package") {
    import other_package_givens.given
    val res = Map().parseQueryStringMap[other_package.PageReq]
    assertEquals(res, other_package.PageReq(42))
  }

  test("parse named tuple") {
    val res = Map("q" -> Seq("searchme"), "page" -> Seq("42")).parseQueryStringMap[(q: String, page: Int)]
    assertEquals(res, (q = "searchme", page = 42))

    val present = Map("opt" -> Seq("value")).parseQueryStringMap[(opt: Option[String])]
    assertEquals(present, (opt = Some("value")))

    val empty = Map("opt" -> Seq("")).parseQueryStringMap[(opt: Option[String])]
    assertEquals(empty, (opt = None))

    val absent = Map.empty[String, Seq[String]].parseQueryStringMap[(opt: Option[String])]
    assertEquals(absent, (opt = None))

    val invalid = intercept[ParsingException] {
      Map("opt" -> Seq("not_an_int")).parseQueryStringMap[(opt: Option[Int])]
    }
    assertEquals(invalid.errors, Seq(ParseError(".opt[0]", "invalid Int", Some("not_an_int"))))
  }

  test("parse and write Option wrapping a named tuple") {
    type Named = (name: String, age: Int)
    val value: (person: Option[Named]) = (person = Some((name = "Ada", age = 37)))
    val serialized = value.toQueryStringMap()
    assertEquals(serialized, Map("person[0].name" -> Seq("Ada"), "person[0].age" -> Seq("37")))

    assertEquals(serialized.parseQueryStringMap[(person: Option[Named])], value)

    val noBrackets = value.toQueryStringMap(DefaultQuersonConfig.withSeqNoBrackets)
    assertEquals(
      noBrackets,
      Map("person.name" -> Seq("Ada"), "person.age" -> Seq("37"))
    )
    assertEquals(noBrackets.parseQueryStringMap[(person: Option[Named])], value)

    val noBracketsInvalid = intercept[ParsingException] {
      Map("person.name" -> Seq("Ada"), "person.age" -> Seq("not_an_int"))
        .parseQueryStringMap[(person: Option[Named])]
    }
    assertEquals(noBracketsInvalid.errors, Seq(ParseError(".person.age", "invalid Int", Some("not_an_int"))))

    val absent = Map.empty[String, Seq[String]].parseQueryStringMap[(person: Option[Named])]
    assertEquals(absent, (person = None))

    val empty = Map("person" -> Seq("")).parseQueryStringMap[(person: Option[Named])]
    assertEquals(empty, (person = None))

    val invalid = intercept[ParsingException] {
      Map("person[0].name" -> Seq("Ada"), "person[0].age" -> Seq("not_an_int"))
        .parseQueryStringMap[(person: Option[Named])]
    }
    assertEquals(invalid.errors, Seq(ParseError(".person[0].age", "invalid Int", Some("not_an_int"))))

    val nested: (person: Option[Option[Named]]) = (person = Some(Some((name = "Ada", age = 37))))
    assertEquals(
      nested.toQueryStringMap().parseQueryStringMap[(person: Option[Option[Named]])],
      nested
    )
  }

  test("parse union type") {
    locally {
      val res = Map("id" -> Seq("myid1")).parseQueryStringMap[(id: String | Int)]
      assertEquals(res, (id = "myid1"))
    }
    locally {
      val res = Map("stuff" -> Seq("true")).parseQueryStringMap[(stuff: Int | Boolean)]
      assertEquals(res, (stuff = true))
    }
    locally {
      val res1 = Map("color" -> Seq("Red")).parseQueryStringMap[QueryEnum | QuerySeq]
      assertEquals(res1, QueryEnum(Color.Red))
      val res2 = Map("a" -> Seq("Red")).parseQueryStringMap[QueryEnum | QuerySeq]
      assertEquals(res2, QuerySeq(Seq("Red")))
    }
    locally { // combining named tuples with a union
       val res1 = Map("firstname" -> Seq("Mujo")).parseQueryStringMap[(firstname: String) | (lastname: String)]
       assertEquals(res1, (firstname = "Mujo"))
       val res2 = Map("lastname" -> Seq("Hrnjica")).parseQueryStringMap[(firstname: String) | (lastname: String)]
       assertEquals(res2, (lastname = "Hrnjica"))
    }
    locally {
      val res = Map("right" -> Seq("value")).parseQueryStringMap[(left: Option[String]) | (right: String)]
      assertEquals(res, (right = "value"))
      val absent = Map.empty[String, Seq[String]].parseQueryStringMap[(left: Option[String]) | (right: String)]
      assertEquals(absent, (left = None))
      val ambiguous = Map("left" -> Seq("left"), "right" -> Seq("right"))
        .parseQueryStringMap[(left: Option[String]) | (right: String)]
      assertEquals(ambiguous, (left = Some("left")))
    }
    locally {
      type First = (first: Option[String], marker: Option[Int])
      type Second = (second: Option[String])
      type Third = (third: String)

      val suppliedFirst = Map("first" -> Seq("one"), "marker" -> Seq("2"))
        .parseQueryStringMap[First | Second | Third]
      assertEquals(suppliedFirst, (first = Some("one"), marker = Some(2)))

      val suppliedThird = Map("third" -> Seq("three")).parseQueryStringMap[First | Second | Third]
      assertEquals(suppliedThird, (third = "three"))
    }
    locally {
      val res = Map("status" -> Seq("2")).parseQueryStringMap[(status: 1 | 2 | 3)]
      assertEquals(res, (status = 2))
    }
  }

}

package other_package_givens {
  given QueryStringRW[other_package.PageReq] = QueryStringRW.derived
}
