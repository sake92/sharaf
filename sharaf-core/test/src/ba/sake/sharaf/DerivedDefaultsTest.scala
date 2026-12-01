package ba.sake.sharaf

import scala.collection.immutable.SeqMap
import ba.sake.querson.*
import ba.sake.formson.*

/** `Multipart.Limits` is compiled in another module, so the derivation macros only see it through TASTy, where default
  * expression trees are absent unless that module was compiled with -Yretain-trees.
  */
class DerivedDefaultsTest extends munit.FunSuite {

  test("QueryStringRW derivation uses defaults of a case class from another module") {
    given QueryStringRW[Multipart.Limits] = QueryStringRW.derived
    assertEquals(
      Map("parts" -> Seq("7")).parseQueryStringMap[Multipart.Limits],
      Multipart.Limits(parts = 7)
    )
  }

  test("FormDataRW derivation uses defaults of a case class from another module") {
    given FormDataRW[Multipart.Limits] = FormDataRW.derived
    assertEquals(
      SeqMap("parts" -> Seq(FormValue.Str("7"))).parseFormDataMap[Multipart.Limits],
      Multipart.Limits(parts = 7)
    )
  }
}
