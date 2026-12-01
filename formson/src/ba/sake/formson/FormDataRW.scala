package ba.sake.formson

import java.net.*
import java.nio.file.Path
import java.time.*
import java.util.UUID
import scala.deriving.*
import scala.compiletime.summonInline
import NamedTuple.AnyNamedTuple
import NamedTuple.Names
import NamedTuple.DropNames
import NamedTuple.withNames
import scala.compiletime.*
import scala.quoted.*
import scala.reflect.ClassTag
import scala.collection.immutable.SeqMap
import scala.collection.mutable
import scala.util.Try
import ba.sake.formson.FormData.*

/** Maps a `T` to/from form data map
  */
trait FormDataRW[T] {

  def write(path: String, value: T): FormData

  def parse(path: String, formData: FormData): T

  /** Global default for `T` when key is missing.
    */
  def default: Option[T] = None

  def bimap[U](f: U => T, g: T => U, default: Option[U] = None): FormDataRW[U] =
    val self = this
    val _default = default
    new FormDataRW[U] {
      override def parse(path: String, formData: FormData): U =
        g(self.parse(path, formData))
      override def write(path: String, value: U): FormData =
        self.write(path, f(value))
      override def default: Option[U] = _default
    }
}

object FormDataRW extends LowPriorityFormDataRWInstances {

  def apply[T](using instance: FormDataRW[T]): FormDataRW[T] = instance

  given [T <: Singleton](using v: ValueOf[T]): FormDataRW[T] with {
    private val expected = v.value.toString

    override def write(path: String, value: T): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): T =
      val str = FormDataRW[String].parse(path, formData)
      if str == expected then v.value
      else
        throw ParsingException(
          ParseError(path, s"expected literal '$expected' but got '$str'", Some(str))
        )
  }

  given FormDataRW[String] with {
    override def write(path: String, value: String): FormData =
      Simple(FormValue.Str(value))

    override def parse(path: String, formData: FormData): String = formData match
      case Simple(FormValue.Str(value))                    => value
      case Sequence(Seq(Simple(FormValue.Str(value)), _*)) => value
      case Sequence(Seq())                                 => parseError(path, s"is missing")
      case other                                           => parseError(path, s"has invalid type: ${other.tpe}")
  }

  given FormDataRW[Int] with {
    override def write(path: String, value: Int): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Int =
      val str = FormDataRW[String].parse(path, formData)
      str.toIntOption.getOrElse(typeError(path, "Int", str))
  }

  given FormDataRW[Long] with {
    override def write(path: String, value: Long): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Long =
      val str = FormDataRW[String].parse(path, formData)
      str.toLongOption.getOrElse(typeError(path, "Long", str))
  }

  given FormDataRW[Double] with {
    override def write(path: String, value: Double): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Double =
      val str = FormDataRW[String].parse(path, formData)
      str.toDoubleOption.getOrElse(typeError(path, "Double", str))
  }

  given FormDataRW[Boolean] with {
    override def write(path: String, value: Boolean): FormData =
      FormDataRW[String].write(path, if value then "true" else "false")

    override def parse(path: String, formData: FormData): Boolean =
      val str = FormDataRW[String].parse(path, formData)
      str.toBooleanOption.getOrElse(typeError(path, "Boolean", str))
  }

  given FormDataRW[UUID] with {
    override def write(path: String, value: UUID): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): UUID =
      val str = FormDataRW[String].parse(path, formData)
      Try(UUID.fromString(str)).toOption.getOrElse(typeError(path, "UUID", str))
  }

  // java.net
  given FormDataRW[URI] with {
    override def write(path: String, value: URI): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): URI =
      val str = FormDataRW[String].parse(path, formData)
      Try(URI(str)).toOption.getOrElse(typeError(path, "URI", str))
  }

  given FormDataRW[URL] with {
    override def write(path: String, value: URL): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): URL =
      val str = FormDataRW[String].parse(path, formData)
      Try(URI(str).toURL).toOption.getOrElse(typeError(path, "URL", str))
  }

  // java.time
  given FormDataRW[Instant] with {
    override def write(path: String, value: Instant): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Instant =
      val str = FormDataRW[String].parse(path, formData)
      Try(Instant.parse(str)).toOption.getOrElse(typeError(path, "Instant", str))
  }

  given FormDataRW[LocalDate] with {
    override def write(path: String, value: LocalDate): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): LocalDate =
      val str = FormDataRW[String].parse(path, formData)
      Try(LocalDate.parse(str)).toOption.getOrElse(typeError(path, "LocalDate", str))
  }

  given FormDataRW[LocalDateTime] with {
    override def write(path: String, value: LocalDateTime): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): LocalDateTime =
      val str = FormDataRW[String].parse(path, formData)
      Try(LocalDateTime.parse(str)).toOption.getOrElse(typeError(path, "LocalDateTime", str))
  }

  given FormDataRW[Duration] with {
    override def write(path: String, value: Duration): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Duration =
      val str = FormDataRW[String].parse(path, formData)
      Try(Duration.parse(str)).toOption.getOrElse(typeError(path, "Duration", str))
  }

  given FormDataRW[Period] with {
    override def write(path: String, value: Period): FormData =
      FormDataRW[String].write(path, value.toString)

    override def parse(path: String, formData: FormData): Period =
      val str = FormDataRW[String].parse(path, formData)
      Try(Period.parse(str)).toOption.getOrElse(typeError(path, "Period", str))
  }

  given FormDataRW[Path] with {
    override def write(path: String, value: Path): FormData =
      Simple(FormValue.File(value))

    override def parse(path: String, formData: FormData): Path = formData match
      case Simple(FormValue.File(value))                    => value
      case Sequence(Seq(Simple(FormValue.File(value)), _*)) => value
      case Sequence(Seq())                                  => parseError(path, "is missing")
      case other                                            => parseError(path, s"has invalid type: ${other.tpe}")
  }

  given FormDataRW[Array[Byte]] with {
    override def write(path: String, value: Array[Byte]): FormData =
      Simple(FormValue.ByteArray(value))

    override def parse(path: String, formData: FormData): Array[Byte] = formData match
      case Simple(FormValue.ByteArray(value))                    => value
      case Sequence(Seq(Simple(FormValue.ByteArray(value)), _*)) => value
      case Sequence(Seq())                                       => parseError(path, "is missing")
      case other =>
        parseError(path, s"has invalid type: ${other.tpe}")
  }

  given [T](using rw: FormDataRW[T]): FormDataRW[Option[T]] with {
    override def write(path: String, value: Option[T]): FormData =
      FormDataRW[Seq[T]].write(path, value.toSeq)

    override def parse(path: String, formData: FormData): Option[T] = formData match
      case Sequence(values) if values.forall(_.isInstanceOf[Simple]) =>
        val firstNonEmptyIndex = FormDataRW[Seq[String]].parse(path, formData).indexWhere(_.nonEmpty)
        Option.when(firstNonEmptyIndex >= 0) {
          FormDataRW[Seq[T]].parse(path, formData)(firstNonEmptyIndex)
        }
      case Sequence(values) =>
        val firstNonEmptyIndex = values.indexWhere {
          case Simple(FormValue.Str(value)) => value.nonEmpty
          case _                            => true
        }
        Option.when(firstNonEmptyIndex >= 0) {
          rw.parse(s"$path[$firstNonEmptyIndex]", values(firstNonEmptyIndex))
        }
      case obj: Obj =>
        Some(rw.parse(path, obj))
      case other =>
        val firstNonEmptyIndex = FormDataRW[Seq[String]].parse(path, other).indexWhere(_.nonEmpty)
        Option.when(firstNonEmptyIndex >= 0) {
          FormDataRW[Seq[T]].parse(path, other)(firstNonEmptyIndex)
        }

    override def default: Option[Option[T]] = Some(None)
  }

  /* collections */
  given [T](using rw: FormDataRW[T]): FormDataRW[Seq[T]] with {
    override def write(path: String, values: Seq[T]): FormData =
      val data = values.map(v => rw.write(path, v))
      Sequence(data)

    override def parse(path: String, formData: FormData): Seq[T] = formData match
      case Sequence(values) => parseRethrowingErrors(path, values)
      case other            => typeMismatchError(path, "Seq", other, None)

    override def default: Option[Seq[T]] = Some(Seq.empty)
  }

  given [T](using rw: FormDataRW[T]): FormDataRW[List[T]] with {
    override def write(path: String, values: List[T]): FormData =
      val data = values.map(v => rw.write(path, v))
      Sequence(data)

    override def parse(path: String, formData: FormData): List[T] = formData match
      case Sequence(values) => parseRethrowingErrors(path, values).toList
      case other            => typeMismatchError(path, "List", other, None)

    override def default: Option[List[T]] = Some(List.empty)
  }

  given [T](using rw: FormDataRW[T]): FormDataRW[Set[T]] with {
    override def write(path: String, values: Set[T]): FormData =
      FormDataRW[Seq[T]].write(path, values.toSeq)

    override def parse(path: String, formData: FormData): Set[T] = formData match
      case Sequence(values) => parseRethrowingErrors(path, values).toSet
      case other            => typeMismatchError(path, "Set", other, None)

    override def default: Option[Set[T]] = Some(Set.empty)
  }

  private def parseRethrowingErrors[T](path: String, values: Seq[FormData])(using
      rw: FormDataRW[T]
  ): Seq[T] = {
    val parsedValues = mutable.ArrayDeque.empty[T]
    val keyErrors = mutable.ArrayDeque.empty[ParseError]
    values.zipWithIndex.foreach { case (v, i) =>
      val subPath = s"$path[$i]"
      try {
        parsedValues += rw.parse(subPath, v)
      } catch {
        case pe: ParsingException =>
          keyErrors ++= pe.errors
      }
    }
    if keyErrors.nonEmpty then throw ParsingException(keyErrors.toSeq)

    parsedValues.toSeq
  }

  /* macro derived instances */
  inline def derived[T]: FormDataRW[T] = ${ derivedMacro[T] }

  private def derivedMacro[T: Type](using Quotes): Expr[FormDataRW[T]] = {
    import quotes.reflect.*

    def isAnnotation(a: quotes.reflect.Term): Boolean =
      a.tpe.typeSymbol.maybeOwner.isNoSymbol ||
        a.tpe.typeSymbol.owner.fullName != "scala.annotation.internal"

    // only summon ProductOf ??
    val mirror: Expr[Mirror.Of[T]] = Expr.summon[Mirror.Of[T]].getOrElse {
      report.errorAndAbort(
        s"Cannot derive FormDataRW[${Type.show[T]}] automatically because ${Type.show[T]} is not an ADT"
      )
    }

    mirror match
      case '{
            type label <: Tuple;
            $m: Mirror.ProductOf[T] { type MirroredElemTypes = elementTypes; type MirroredElemLabels = `label` }
          } =>
        val rwInstancesExpr = summonInstances[T, elementTypes]
        val rwInstances = Expr.ofList(rwInstancesExpr)
        val labels = Expr(Type.valueOfTuple[label].map(_.toList.map(_.toString)).getOrElse(List.empty))
        val defaultValues = defaultValuesExpr[T]

        '{
          new FormDataRW[T] {
            override def write(path: String, value: T): FormData = {
              val formDataMap = mutable.LinkedHashMap.empty[String, FormData]
              val valueAsProd = ${ 'value.asExprOf[Product] }
              $labels.zip(valueAsProd.productIterator).zip($rwInstances).foreach { case ((k, v), rw) =>
                val res = rw.asInstanceOf[FormDataRW[Any]].write(k, v)
                formDataMap += (k -> res)
              }
              Obj(SeqMap.from(formDataMap))
            }

            override def parse(path: String, formData: FormData): T = {
              val qParamsMap =
                if formData.isInstanceOf[Obj] then formData.asInstanceOf[Obj].values
                else typeMismatchError(path, "Object", formData, None)

              val arguments = mutable.ArrayDeque.empty[Any]
              val keyErrors = mutable.ArrayDeque.empty[ParseError]
              val defaultValuesMap = $defaultValues.toMap

              $labels.zip($rwInstances).foreach { case (label, rw) =>
                val keyPath = if path.isBlank then label else s"$path.$label"
                val keyPresent = qParamsMap.contains(label)

                val globalDefault = rw.default
                val hasGlobalDefault = globalDefault.nonEmpty

                val defaultOpt = defaultValuesMap(label)
                val hasLocalDefault = defaultOpt.isDefined

                if !keyPresent && !hasGlobalDefault && !hasLocalDefault then
                  keyErrors += ParseError(keyPath, "is missing")
                else {
                  val argOpt = qParamsMap
                    .get(label)
                    .flatMap { formData =>
                      try {
                        Some(rw.parse(keyPath, formData))
                      } catch {
                        case pe: ParsingException =>
                          keyErrors ++= pe.errors
                          None
                      }
                    }

                  argOpt
                    .orElse(defaultOpt.map(_()))
                    .orElse(globalDefault)
                    .foreach { arg =>
                      arguments += arg
                    }
                }
              }

              if keyErrors.nonEmpty then throw ParsingException(keyErrors.toSeq)

              $m.fromProduct(Tuple.fromArray(arguments.toArray))
            }
          }
        }

      case '{
            type label <: Tuple;
            $m: Mirror.SumOf[T] { type MirroredElemTypes = elementTypes; type MirroredElemLabels = `label` }
          } =>
        val labels = Expr(Type.valueOfTuple[label].map(_.toList.map(_.toString)).getOrElse(List.empty))

        val isSingleCasesEnum = isSingletonCasesEnum[T]
        if isSingleCasesEnum then {
          val companion = TypeRepr.of[T].typeSymbol.companionModule.termRef
          val valueOfSelect = Select.unique(Ident(companion), "valueOf").symbol
          '{
            new FormDataRW[T] {
              override def write(path: String, value: T): FormData =
                val index = $m.ordinal(value)
                val label = $labels(index)
                FormDataRW[String].write(path, label)

              override def parse(path: String, formData: FormData): T =
                ${
                  val labelQuote = '{ FormDataRW[String].parse(path, formData) }
                  val tryBlock =
                    Block(Nil, Apply(Select(Ident(companion), valueOfSelect), List(labelQuote.asTerm))).asExprOf[T]
                  '{
                    try {
                      $tryBlock
                    } catch {
                      case _: IllegalArgumentException =>
                        throw ParsingException(
                          ParseError(
                            path,
                            s"Enum value not found: '${$labelQuote}'. Possible values: ${$labels.map(l => s"'$l'").mkString(", ")}",
                            Some($labelQuote)
                          )
                        )
                    }
                  }
                }
            }
          }
        } else {
          val rwInstancesExpr = summonInstances[T, elementTypes]
          val rwInstances = Expr.ofList(rwInstancesExpr)
          val annotations = Expr.ofList(TypeRepr.of[T].typeSymbol.annotations.filter(isAnnotation).map(_.asExpr))

          '{
            val discrOpt = $annotations.find(_.isInstanceOf[discriminator]).map(_.asInstanceOf[discriminator])
            val discrName = discrOpt.map(_.name).getOrElse("@type")
            new FormDataRW[T] {
              override def write(path: String, value: T): FormData =
                val index = $m.ordinal(value)
                val typeName = $labels(index)
                val rw = $rwInstances(index)
                val res = rw.asInstanceOf[FormDataRW[Any]].write(path, value).asInstanceOf[FormData.Obj]
                val newValues = res.values + (discrName -> FormData.Simple(FormValue.Str(typeName)))
                res.copy(values = newValues)

              override def parse(path: String, formData: FormData): T =

                val tpeNameOpt = formData
                  .asInstanceOf[FormData.Obj]
                  .values
                  .get(discrName)
                  .map {
                    case FormData.Simple(FormValue.Str(value))                             => value
                    case FormData.Sequence(Seq(FormData.Simple(FormValue.Str(value)), _*)) => value
                    case other =>
                      throw ParsingException(
                        ParseError(
                          path,
                          s"${discrName} has wrong type: '$other'."
                        )
                      )
                  }
                tpeNameOpt match
                  case Some(typeName) =>
                    val idx = $labels.indexWhere(_ == typeName)
                    if idx < 0 then
                      throw ParsingException(
                        ParseError(
                          path,
                          s"Subtype not found: '$typeName'. Possible values: ${$labels.map(l => s"'$l'").mkString(", ")}"
                        )
                      )
                    val rw = $rwInstances(idx)
                    rw.parse(path, formData).asInstanceOf[T]
                  case None => throw ParsingException(ParseError(path, s"${discrName} not present"))
            }
          }
        }

      case _ => report.errorAndAbort(s"Sum types are not supported ")
  }

  inline given autoderiveUnion[T: IsUnion]: FormDataRW[T] = ${ deriveUnionTC[T] }

  private def deriveUnionTC[T: Type](using Quotes): Expr[FormDataRW[T]] = {
    import quotes.reflect.*
    TypeRepr.of[T] match {
      case OrType(left, right) =>
        left.asType match {
          case '[l] =>
            right.asType match {
              case '[r] =>
                val leftMatcher = matchingFieldsExpr[l]
                val rightMatcher = matchingFieldsExpr[r]
                '{
                  new FormDataRW[T] {
                    override def write(path: String, value: T): FormData = value match {
                      case a: l => summonInline[FormDataRW[l]].write(path, a)
                      case b: r => summonInline[FormDataRW[r]].write(path, b)
                    }
                    override def parse(path: String, formData: FormData): T = {
                      val leftRW = summonInline[FormDataRW[l]]
                      val rightRW = summonInline[FormDataRW[r]]
                      if !$leftMatcher(formData) && $rightMatcher(formData) then rightRW.parse(path, formData).asInstanceOf[T]
                      else
                        try leftRW.parse(path, formData).asInstanceOf[T]
                        catch case _: FormsonException => rightRW.parse(path, formData).asInstanceOf[T]
                    }
                  }
                }
            }
        }
      case _ =>
        report.errorAndAbort(s"Cannot automatically derive FormDataRW for non-union type ${Type.show[T]}")
    }
  }

  private def matchingFieldsExpr[T: Type](using Quotes): Expr[FormData => Boolean] = {
    import quotes.reflect.*
    TypeRepr.of[T].dealias match {
      case OrType(left, right) =>
        left.asType match {
          case '[l] =>
            right.asType match {
              case '[r] =>
                val leftMatcher = matchingFieldsExpr[l]
                val rightMatcher = matchingFieldsExpr[r]
                '{ (formData: FormData) => $leftMatcher(formData) || $rightMatcher(formData) }
            }
        }
      case tpe if tpe.typeSymbol == TypeRepr.of[(field: Int)].typeSymbol =>
        val fieldNames = namedTupleFieldNames(tpe)
        val fieldNamesExpr = Expr(fieldNames)
        '{
          (formData: FormData) => formData match {
            case Obj(fields) => $fieldNamesExpr.exists(fields.contains)
            case _            => false
          }
        }
      case _ => '{ (_: FormData) => true }
    }
  }

  private def namedTupleFieldNames(using quotes: Quotes)(tpe: quotes.reflect.TypeRepr): List[String] = {
    import quotes.reflect.*
    tpe match {
      case AppliedType(_, namesType :: _ :: Nil) =>
        namesType match {
          case AppliedType(_, nameTypes) =>
            nameTypes.flatMap(_.dealias match {
              case ConstantType(StringConstant(name)) => Some(name)
              case _                                  => None
            })
          case _ => Nil
        }
      case _ => Nil
    }
  }

  /* macro utils */
  private def summonInstances[T: Type, Elems: Type](using Quotes): List[Expr[FormDataRW[?]]] =
    Type.of[Elems] match
      case '[elem *: elems] => deriveOrSummon[T, elem] :: summonInstances[T, elems]
      case '[EmptyTuple]    => Nil

  private def deriveOrSummon[T: Type, Elem: Type](using Quotes): Expr[FormDataRW[Elem]] =
    Type.of[Elem] match
      case '[T] => deriveRec[T, Elem]
      case _    => '{ summonInline[FormDataRW[Elem]] }

  private def deriveRec[T: Type, Elem: Type](using Quotes): Expr[FormDataRW[Elem]] =
    Type.of[T] match
      case '[Elem] => '{ error("infinite recursive derivation") }
      case _       => derivedMacro[Elem] // recursive derivation

  private def isSingletonCasesEnum[T: Type](using Quotes): Boolean =
    import quotes.reflect.*
    val ts = TypeRepr.of[T].typeSymbol
    ts.flags.is(Flags.Enum) && ts.companionClass.methodMember("values").nonEmpty

  // Calls the compiler-generated `Companion.<init>$default$N` method for each field with a default.
  // Unlike reading the default expression's tree, this works without -Yretain-trees.
  private def defaultValuesExpr[T: Type](using Quotes): Expr[List[(String, Option[() => Any])]] =
    import quotes.reflect.*
    val tpe = TypeRepr.of[T].dealias
    val sym = tpe.typeSymbol
    val companion = sym.companionModule
    val terms = sym.primaryConstructor.paramSymss.flatten
      .filter(_.isTerm)
      .zipWithIndex
      .map { case (param, i) =>
        val defaultValue = Option
          .when(param.flags.is(Flags.HasDefault)) {
            companion.declaredMethod(s"$$lessinit$$greater$$default$$${i + 1}").headOption
          }
          .flatten
          .map { defaultMethod =>
            val select = Ref(companion).select(defaultMethod)
            val takesTypeParams = defaultMethod.paramSymss.headOption.exists(_.exists(_.isType))
            val call = if takesTypeParams then select.appliedToTypes(tpe.typeArgs) else select
            call.asExprOf[Any]
          }
        val label = Expr(param.name)
        defaultValue match
          case None        => '{ $label -> None }
          case Some(value) => '{ $label -> Some(() => $value) }
      }
    Expr.ofList(terms)

  /* utils */
  private def typeError(path: String, tpe: String, value: Any): Nothing =
    throw ParsingException(ParseError(path, s"invalid $tpe", Some(value)))

  private def typeMismatchError(
      path: String,
      expectedType: String,
      formData: FormData,
      value: Option[Any]
  ): Nothing =
    throw ParsingException(
      ParseError(path, s"should be ${expectedType} but it is ${formData.tpe}", value)
    )

  private def parseError(path: String, msg: String): Nothing =
    throw ParsingException(ParseError(path, msg))
}

private[formson] trait LowPriorityFormDataRWInstances {

  inline given autoderiveNamedTuple[T <: AnyNamedTuple]: FormDataRW[T] = {
    val fieldNames = compiletime.constValueTuple[Names[T]].productIterator.asInstanceOf[Iterator[String]].toSeq
    val tcInstances =
      compiletime
        .summonAll[Tuple.Map[DropNames[T], FormDataRW]]
        .productIterator
        .asInstanceOf[Iterator[FormDataRW[Any]]]
        .toSeq
    deriveNamedTupleTC[T](fieldNames, tcInstances)
  }

  private def deriveNamedTupleTC[T](fieldNames: Seq[String], tcInstances: Seq[FormDataRW[Any]]) =
    new FormDataRW[T] {
      override def write(path: String, value: T): FormData =
        val fieldValues = value.asInstanceOf[Tuple].productIterator.asInstanceOf[Iterator[Any]]
        val fdFields = fieldNames.zip(fieldValues).zip(tcInstances).map { case ((name, v), rw) =>
          name -> rw.write(s"$path.$name", v)
        }
        FormData.Obj(SeqMap.from(fdFields))

      override def parse(path: String, formData: FormData): T = formData match {
        case FormData.Obj(fields) =>
          val fieldMap = fields.toMap
          val parsedValues = fieldNames.zip(tcInstances).map { case (name, rw) =>
            fieldMap.get(name) match {
              case Some(jv) => rw.parse(s"$path.$name", jv)
              case None     => rw.default.getOrElse(throw ParsingException(ParseError(s"$path.$name", "is missing")))
            }
          }
          val tupleValue = Tuple.fromArray(parsedValues.toArray)
          withNames(tupleValue).asInstanceOf[T]
        case _ =>
          throw ParsingException(
            ParseError(path, s"should be Object but it is ${formData.tpe}")
          )
      }
    }

}
