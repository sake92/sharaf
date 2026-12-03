package ba.sake.sharaf.routing

import java.util.UUID
import scala.compiletime.summonInline
import scala.deriving.*
import scala.quoted.*
import scala.util.Try

// typeclass for converting a path parameter to T
trait FromPathParam[T]:
  def parse(str: String): Option[T]

object FromPathParam {
  given [T <: Singleton](using v: ValueOf[T]): FromPathParam[T] with {
    override def parse(str: String): Option[T] =
      Option.when(str == v.value.toString)(v.value)
  }

  inline given autoderiveUnion[T: IsUnion]: FromPathParam[T] = ${ deriveUnionTC[T] }

  private def deriveUnionTC[T: Type](using Quotes): Expr[FromPathParam[T]] = {
    import quotes.reflect.*
    TypeRepr.of[T] match {
      case OrType(left, right) =>
        left.asType match {
          case '[l] =>
            right.asType match {
              case '[r] =>
                '{
                  new FromPathParam[T] {
                    override def parse(str: String): Option[T] =
                      summonInline[FromPathParam[l]]
                        .parse(str)
                        .asInstanceOf[Option[T]]
                        .orElse(
                          summonInline[FromPathParam[r]].parse(str).asInstanceOf[Option[T]]
                        )
                  }
                }
            }
        }
      case _ =>
        report.errorAndAbort(
          s"Cannot automatically derive FromPathParam for non-union type ${Type.show[T]}"
        )
    }
  }

  given FromPathParam[String] with {
    def parse(str: String): Option[String] = Some(str)
  }
  given FromPathParam[Int] with {
    def parse(str: String): Option[Int] = str.toIntOption
  }
  given FromPathParam[Long] with {
    def parse(str: String): Option[Long] = str.toLongOption
  }
  given FromPathParam[UUID] with {
    def parse(str: String): Option[UUID] = Try(UUID.fromString(str)).toOption
  }

  /* macro derivation */
  inline def derived[T]: FromPathParam[T] = ${ derivedMacro[T] }

  @annotation.nowarn("msg=unused pattern variable")
  private def derivedMacro[T: Type](using Quotes): Expr[FromPathParam[T]] = {
    import quotes.reflect.*

    val mirror: Expr[Mirror.Of[T]] = Expr.summon[Mirror.Of[T]].getOrElse {
      report.errorAndAbort(
        s"Cannot derive FromPathParam[${Type.show[T]}] automatically because ${Type.show[T]} is not an ADT"
      )
    }

    mirror match
      case '{
            $m: Mirror.ProductOf[T]
          } =>
        report.errorAndAbort(
          s"Cannot derive FromPathParam[${Type.show[T]}] automatically because product types are not supported"
        )

      case '{
            type label <: Tuple;
            $m: Mirror.SumOf[T] { type MirroredElemLabels = `label` }
          } =>
        val isSingleCasesEnum = isSingletonCasesEnum[T]
        if !isSingleCasesEnum then
          report.errorAndAbort(
            s"Cannot derive FromPathParam[${Type.show[T]}] automatically because ${Type.show[T]} is not a singleton-cases enum"
          )

        val companion = TypeRepr.of[T].typeSymbol.companionModule.termRef
        val valueOfSelect = Select.unique(Ident(companion), "valueOf").symbol
        '{
          new FromPathParam[T] {
            override def parse(str: String): Option[T] =
              ${
                val labelQuote = 'str
                val tryBlock =
                  Block(Nil, Apply(Select(Ident(companion), valueOfSelect), List(labelQuote.asTerm))).asExprOf[T]
                '{
                  try {
                    Option($tryBlock)
                  } catch {
                    case _: IllegalArgumentException =>
                      None
                  }
                }
              }
          }
        }

      case _ => report.errorAndAbort("Not supported")
  }

  private def isSingletonCasesEnum[T: Type](using Quotes): Boolean =
    import quotes.reflect.*
    val ts = TypeRepr.of[T].typeSymbol
    ts.flags.is(Flags.Enum) && ts.companionClass.methodMember("values").nonEmpty

}
