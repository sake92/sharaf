package ba.sake.querson

import java.net.URI
import java.time.*
import java.util.UUID

enum Color derives QueryStringRW:
  case Red
  case Blue

case class QuerySimple(
    str: String,
    strOpt: Option[String],
    int: Int,
    uuid: UUID,
    url: URI,
    instant: Instant,
    ldt: LocalDateTime,
    duration: Duration,
    period: Period
) derives QueryStringRW
case class QuerySimpleReservedChars(`what%the&stu$f?@[]`: String) derives QueryStringRW

case class QueryEnum(color: Color) derives QueryStringRW

case class QuerySeq(a: Seq[String]) derives QueryStringRW
case class QuerySeqSeq(a: Seq[Seq[String]]) derives QueryStringRW

case class QueryNested(search: String, p: Page) derives QueryStringRW
case class Page(number: Int, size: Int) derives QueryStringRW

// Option and Seq have global defaults (in typeclass instance)
case class QueryDefaults(q: String = "default", opt: Option[String], seq: Seq[String]) derives QueryStringRW
case class QueryNestedDefaults(search: String = "default", p: Page = Page(0, 10)) derives QueryStringRW

package other_package {
  case class PageReq(
      num: Int = 42
  )
}

// defaults are read from generated `<init>$default$N` methods, so these work without -Yretain-trees
case class QueryGenericDefaults[A](a: A, label: String = "generic", items: Seq[A] = Seq.empty[A])
object QueryGenericDefaults {
  given QueryStringRW[QueryGenericDefaults[Int]] = QueryStringRW.derived
}
case class QueryCompanionDefaults(size: Int = QueryCompanionDefaults.DefaultSize) derives QueryStringRW
object QueryCompanionDefaults {
  val DefaultSize = 25
}
