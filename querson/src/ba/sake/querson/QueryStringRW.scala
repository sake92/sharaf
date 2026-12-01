package ba.sake.querson

import java.net.*
import java.time.*
import java.util.UUID

import scala.quoted.*
import scala.compiletime.summonInline
import NamedTuple.AnyNamedTuple
import NamedTuple.Names
import NamedTuple.DropNames
import NamedTuple.withNames
import scala.deriving.Mirror
import scala.reflect.ClassTag
import scala.collection.mutable.ArrayDeque
import scala.util.Try

import QueryStringData.*

/** Maps a `T` to/from query params string map
  */
trait QueryStringRW[T] {

  def write(path: String, value: T): QueryStringData

  def parse(path: String, qsData: QueryStringData): T

  /** Parses a flat map without constructing the intermediate query-string AST. Returns None when the map requires the
    * general nested-key parser.
    */
  def parseFlat(qsMap: QueryStringMap): Option[T] = None

  /** Parses the raw values belonging to one key. */
  def parseValues(path: String, values: Seq[String]): T =
    parse(path, Sequence(values.map(Simple.apply)))

  /** Global default for `T` when key is missing.
    */
  def default: Option[T] = None

  def bimap[U](f: U => T, g: T => U, default: Option[U] = None): QueryStringRW[U] =
    val self = this
    val _default = default
    new QueryStringRW[U] {
      override def parse(path: String, qsData: QueryStringData): U =
        g(self.parse(path, qsData))
      override def parseFlat(qsMap: QueryStringMap): Option[U] =
        self.parseFlat(qsMap).map(g)
      override def parseValues(path: String, values: Seq[String]): U =
        g(self.parseValues(path, values))
      override def write(path: String, value: U): QueryStringData =
        self.write(path, f(value))
      override def default: Option[U] = _default
    }
}

object QueryStringRW extends LowPriorityQueryStringRWInstances {

  def apply[T](using instance: QueryStringRW[T]): QueryStringRW[T] = instance

  given [T <: Singleton](using v: ValueOf[T]): QueryStringRW[T] with {
    private val expected = v.value.toString

    override def write(path: String, value: T): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): T =
      val str = QueryStringRW[String].parse(path, qsData)
      if str == expected then v.value
      else
        throw ParsingException(
          ParseError(path, s"expected literal '$expected' but got '$str'", Some(str))
        )
  }

  given QueryStringRW[String] with {
    override def write(path: String, value: String): QueryStringData =
      Simple(value)

    override def parse(path: String, qsData: QueryStringData): String = qsData match
      case Simple(value)                    => value
      case Sequence(Seq(Simple(value), _*)) => value
      case Sequence(Seq())                  => parseError(path, s"is missing")
      case other                            => parseError(path, s"has invalid type: ${other.tpe}")

    override def parseValues(path: String, values: Seq[String]): String =
      values.headOption.getOrElse(parseError(path, s"is missing"))
  }

  given QueryStringRW[Boolean] with {
    override def write(path: String, value: Boolean): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Boolean =
      val str = QueryStringRW[String].parse(path, qsData)
      str.toBooleanOption.getOrElse(typeError(path, "Boolean", str))

    override def parseValues(path: String, values: Seq[String]): Boolean =
      val str = QueryStringRW[String].parseValues(path, values)
      str.toBooleanOption.getOrElse(typeError(path, "Boolean", str))
  }

  given QueryStringRW[Int] with {
    override def write(path: String, value: Int): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Int =
      val str = QueryStringRW[String].parse(path, qsData)
      str.toIntOption.getOrElse(typeError(path, "Int", str))

    override def parseValues(path: String, values: Seq[String]): Int =
      val str = QueryStringRW[String].parseValues(path, values)
      str.toIntOption.getOrElse(typeError(path, "Int", str))
  }

  given QueryStringRW[Long] with {
    override def write(path: String, value: Long): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Long =
      val str = QueryStringRW[String].parse(path, qsData)
      str.toLongOption.getOrElse(typeError(path, "Long", str))

    override def parseValues(path: String, values: Seq[String]): Long =
      val str = QueryStringRW[String].parseValues(path, values)
      str.toLongOption.getOrElse(typeError(path, "Long", str))
  }

  given QueryStringRW[Double] with {
    override def write(path: String, value: Double): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Double =
      val str = QueryStringRW[String].parse(path, qsData)
      str.toDoubleOption.getOrElse(typeError(path, "Double", str))

    override def parseValues(path: String, values: Seq[String]): Double =
      val str = QueryStringRW[String].parseValues(path, values)
      str.toDoubleOption.getOrElse(typeError(path, "Double", str))
  }

  given QueryStringRW[UUID] with {
    override def write(path: String, value: UUID): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): UUID =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(UUID.fromString(str)).toOption.getOrElse(typeError(path, "UUID", str))

    override def parseValues(path: String, values: Seq[String]): UUID =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(UUID.fromString(str)).toOption.getOrElse(typeError(path, "UUID", str))
  }

  // java.net
  given QueryStringRW[URI] with {
    override def write(path: String, value: URI): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): URI =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(URI(str)).toOption.getOrElse(typeError(path, "URI", str))

    override def parseValues(path: String, values: Seq[String]): URI =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(URI(str)).toOption.getOrElse(typeError(path, "URI", str))
  }

  // java.time
  given QueryStringRW[Instant] with {
    override def write(path: String, value: Instant): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Instant =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(Instant.parse(str)).toOption.getOrElse(typeError(path, "Instant", str))

    override def parseValues(path: String, values: Seq[String]): Instant =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(Instant.parse(str)).toOption.getOrElse(typeError(path, "Instant", str))
  }

  given QueryStringRW[LocalDate] with {
    override def write(path: String, value: LocalDate): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): LocalDate =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(LocalDate.parse(str)).toOption.getOrElse(typeError(path, "LocalDate", str))

    override def parseValues(path: String, values: Seq[String]): LocalDate =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(LocalDate.parse(str)).toOption.getOrElse(typeError(path, "LocalDate", str))
  }

  given QueryStringRW[LocalDateTime] with {
    override def write(path: String, value: LocalDateTime): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): LocalDateTime =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(LocalDateTime.parse(str)).toOption.getOrElse(typeError(path, "LocalDateTime", str))

    override def parseValues(path: String, values: Seq[String]): LocalDateTime =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(LocalDateTime.parse(str)).toOption.getOrElse(typeError(path, "LocalDateTime", str))
  }

  given QueryStringRW[Duration] with {
    override def write(path: String, value: Duration): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Duration =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(Duration.parse(str)).toOption.getOrElse(typeError(path, "Duration", str))

    override def parseValues(path: String, values: Seq[String]): Duration =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(Duration.parse(str)).toOption.getOrElse(typeError(path, "Duration", str))
  }

  given QueryStringRW[Period] with {
    override def write(path: String, value: Period): QueryStringData =
      QueryStringRW[String].write(path, value.toString)

    override def parse(path: String, qsData: QueryStringData): Period =
      val str = QueryStringRW[String].parse(path, qsData)
      Try(Period.parse(str)).toOption.getOrElse(typeError(path, "Period", str))

    override def parseValues(path: String, values: Seq[String]): Period =
      val str = QueryStringRW[String].parseValues(path, values)
      Try(Period.parse(str)).toOption.getOrElse(typeError(path, "Period", str))
  }

  /* collections */
  given [T](using fqsp: QueryStringRW[T]): QueryStringRW[Option[T]] with {
    override def write(path: String, value: Option[T]): QueryStringData =
      QueryStringRW[Seq[T]].write(path, value.toSeq)

    override def parse(path: String, qsData: QueryStringData): Option[T] = qsData match
      case Sequence(values) if values.forall(_.isInstanceOf[Simple]) =>
        val firstNonEmptyIndex = QueryStringRW[Seq[String]].parse(path, qsData).indexWhere(_.nonEmpty)
        Option.when(firstNonEmptyIndex >= 0) {
          QueryStringRW[Seq[T]].parse(path, qsData)(firstNonEmptyIndex)
        }
      case Sequence(values) =>
        val firstNonEmptyIndex = values.indexWhere {
          case Simple(value) => value.nonEmpty
          case _             => true
        }
        Option.when(firstNonEmptyIndex >= 0) {
          fqsp.parse(s"$path[$firstNonEmptyIndex]", values(firstNonEmptyIndex))
        }
      case obj: Obj =>
        Some(fqsp.parse(path, obj))
      case other =>
        val firstNonEmptyIndex = QueryStringRW[Seq[String]].parse(path, other).indexWhere(_.nonEmpty)
        Option.when(firstNonEmptyIndex >= 0) {
          QueryStringRW[Seq[T]].parse(path, other)(firstNonEmptyIndex)
        }

    override def default: Option[Option[T]] = Some(None)
  }

  given [T](using rw: QueryStringRW[T]): QueryStringRW[Seq[T]] with {
    override def write(path: String, values: Seq[T]): QueryStringData =
      val data = values.map(v => rw.write(path, v))
      Sequence(data)

    override def parse(path: String, qsData: QueryStringData): Seq[T] = qsData match
      case Sequence(values) => parseRethrowingErrors(path, values)
      case other            => typeMismatchError(path, "Seq", other, None)

    override def default: Option[Seq[T]] = Some(Seq.empty)
  }

  given [T](using rw: QueryStringRW[T]): QueryStringRW[Set[T]] with {
    override def write(path: String, values: Set[T]): QueryStringData =
      QueryStringRW[Seq[T]].write(path, values.toSeq)

    override def parse(path: String, qsData: QueryStringData): Set[T] = qsData match
      case Sequence(values) => parseRethrowingErrors(path, values).toSet
      case other            => typeMismatchError(path, "Set", other, None)

    override def default: Option[Set[T]] = Some(Set.empty)
  }

  private def parseRethrowingErrors[T](path: String, values: Seq[QueryStringData])(using
      rw: QueryStringRW[T]
  ): Seq[T] = {
    val parsedValues = ArrayDeque.empty[T]
    val keyErrors = ArrayDeque.empty[ParseError]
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
  inline def derived[T]: QueryStringRW[T] = ${ derivedMacro[T] }

  private def derivedMacro[T: Type](using Quotes): Expr[QueryStringRW[T]] = {
    import quotes.reflect.*

    // only summon ProductOf ??
    val mirror: Expr[Mirror.Of[T]] = Expr.summon[Mirror.Of[T]].getOrElse {
      report.errorAndAbort(
        s"Cannot derive QueryStringRW[${Type.show[T]}] automatically because ${Type.show[T]} is not an ADT"
      )
    }

    mirror match
      case '{
            type label <: Tuple;
            $m: Mirror.ProductOf[T] { type MirroredElemTypes = elementTypes; type MirroredElemLabels = `label` }
          } =>
        val rwInstancesExpr = summonInstances[elementTypes]
        val rwInstances = Expr.ofList(rwInstancesExpr)
        val labels = Expr(Type.valueOfTuple[label].map(_.toList.map(_.toString)).getOrElse(List.empty))
        val defaultValues = defaultValuesExpr[T]

        '{
          new QueryStringRW[T] {
            override def write(path: String, value: T): QueryStringData = {
              val queryStringMap = scala.collection.mutable.Map.empty[String, QueryStringData]
              val valueAsProd = ${ 'value.asExprOf[Product] }
              $labels.zip(valueAsProd.productIterator).zip($rwInstances).foreach { case ((k, v), rw) =>
                val res = rw.asInstanceOf[QueryStringRW[Any]].write(k, v)
                queryStringMap += (k -> res)
              }
              Obj(queryStringMap.toMap)
            }

            override def parse(path: String, qsData: QueryStringData): T = {
              val qParamsMap =
                if qsData.isInstanceOf[Obj] then qsData.asInstanceOf[Obj].values
                else typeMismatchError(path, "Object", qsData, None)

              val arguments = ArrayDeque.empty[Any]
              val keyErrors = ArrayDeque.empty[ParseError]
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
                    .flatMap { qsData =>
                      try {
                        Some(rw.parse(keyPath, qsData))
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

            override def parseFlat(qsMap: QueryStringMap): Option[T] = {
              if !qsMap.keysIterator.forall(isFlatKey) then None
              else {
                val arguments = ArrayDeque.empty[Any]
                val keyErrors = ArrayDeque.empty[ParseError]
                val defaultValuesMap = $defaultValues.toMap

                $labels.zip($rwInstances).foreach { case (label, rw) =>
                  val keyPath = label
                  val keyPresent = qsMap.contains(label)

                  val globalDefault = rw.default
                  val hasGlobalDefault = globalDefault.nonEmpty

                  val defaultOpt = defaultValuesMap(label)
                  val hasLocalDefault = defaultOpt.isDefined

                  if !keyPresent && !hasGlobalDefault && !hasLocalDefault then
                    keyErrors += ParseError(keyPath, "is missing")
                  else {
                    val argOpt = qsMap
                      .get(label)
                      .flatMap { values =>
                        try {
                          Some(rw.parseValues(keyPath, values))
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

                Some($m.fromProduct(Tuple.fromArray(arguments.toArray)))
              }
            }
          }
        }

      case '{
            type label <: Tuple;
            $m: Mirror.SumOf[T] { type MirroredElemLabels = `label` }
          } =>
        val labels = Expr(Type.valueOfTuple[label].map(_.toList.map(_.toString)).getOrElse(List.empty))

        val isSingleCasesEnum = isSingletonCasesEnum[T]
        if !isSingleCasesEnum then
          report.errorAndAbort(
            s"Cannot derive QueryStringRW[${Type.show[T]}] automatically because ${Type.show[T]} is not a singleton-cases enum"
          )

        val companion = TypeRepr.of[T].typeSymbol.companionModule.termRef
        val valueOfSelect = Select.unique(Ident(companion), "valueOf").symbol
        '{
          new QueryStringRW[T] {
            override def write(path: String, value: T): QueryStringData =
              val index = $m.ordinal(value)
              val label = $labels(index)
              QueryStringRW[String].write(path, label)

            override def parse(path: String, qsData: QueryStringData): T =
              ${
                val labelQuote = '{ QueryStringRW[String].parse(path, qsData) }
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

      case _ => report.errorAndAbort("Sum types are not supported")
  }

  inline given autoderiveUnion[T: IsUnion]: QueryStringRW[T] = ${ deriveUnionTC[T] }

  private def deriveUnionTC[T: Type](using Quotes): Expr[QueryStringRW[T]] = {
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
                  new QueryStringRW[T] {
                    override def write(path: String, value: T): QueryStringData = value match {
                      case a: l => summonInline[QueryStringRW[l]].write(path, a)
                      case b: r => summonInline[QueryStringRW[r]].write(path, b)
                    }
                    override def parse(path: String, qsData: QueryStringData): T = {
                      val leftRW = summonInline[QueryStringRW[l]]
                      val rightRW = summonInline[QueryStringRW[r]]
                      if ! $leftMatcher(qsData) && $rightMatcher(qsData) then
                        rightRW.parse(path, qsData).asInstanceOf[T]
                      else
                        try leftRW.parse(path, qsData).asInstanceOf[T]
                        catch case _: QuersonException => rightRW.parse(path, qsData).asInstanceOf[T]
                    }
                  }
                }
            }
        }
      case _ =>
        report.errorAndAbort(s"Cannot automatically derive QueryStringRW for non-union type ${Type.show[T]}")
    }
  }

  private def matchingFieldsExpr[T: Type](using Quotes): Expr[QueryStringData => Boolean] = {
    import quotes.reflect.*
    TypeRepr.of[T].dealias match {
      case OrType(left, right) =>
        left.asType match {
          case '[l] =>
            right.asType match {
              case '[r] =>
                val leftMatcher = matchingFieldsExpr[l]
                val rightMatcher = matchingFieldsExpr[r]
                '{ (qsData: QueryStringData) => $leftMatcher(qsData) || $rightMatcher(qsData) }
            }
        }
      case tpe if tpe.typeSymbol == TypeRepr.of[(field: Int)].typeSymbol =>
        val fieldNames = namedTupleFieldNames(tpe)
        val fieldNamesExpr = Expr(fieldNames)
        '{ (qsData: QueryStringData) =>
          qsData match {
            case Obj(fields) => $fieldNamesExpr.exists(fields.contains)
            case _           => false
          }
        }
      case _ => '{ (_: QueryStringData) => true }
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
  private def summonInstances[Elems: Type](using Quotes): List[Expr[QueryStringRW[?]]] =
    Type.of[Elems] match
      case '[elem *: elems] => summonInstance[elem] :: summonInstances[elems]
      case '[EmptyTuple]    => Nil

  private def summonInstance[Elem: Type](using Quotes): Expr[QueryStringRW[Elem]] =
    import quotes.reflect.*
    Expr.summon[QueryStringRW[Elem]].getOrElse {
      report.errorAndAbort(
        s"There is no instance of QueryStringRW[${Type.show[Elem]}] available"
      )
    }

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
      qsData: QueryStringData,
      value: Option[Any]
  ): Nothing =
    throw ParsingException(
      ParseError(path, s"should be ${expectedType} but it is ${qsData.tpe}", value)
    )

  private def parseError(path: String, msg: String): Nothing =
    throw ParsingException(ParseError(path, msg))
}

private[querson] trait LowPriorityQueryStringRWInstances {

  inline given autoderiveNamedTuple[T <: AnyNamedTuple]: QueryStringRW[T] = {
    val fieldNames = compiletime.constValueTuple[Names[T]].productIterator.asInstanceOf[Iterator[String]].toSeq
    val tcInstances =
      compiletime
        .summonAll[Tuple.Map[DropNames[T], QueryStringRW]]
        .productIterator
        .asInstanceOf[Iterator[QueryStringRW[Any]]]
        .toSeq
    deriveNamedTupleTC[T](fieldNames, tcInstances)
  }

  private def deriveNamedTupleTC[T](fieldNames: Seq[String], tcInstances: Seq[QueryStringRW[Any]]) =
    new QueryStringRW[T] {
      override def write(path: String, value: T): QueryStringData =
        val fieldValues = value.asInstanceOf[Tuple].productIterator.asInstanceOf[Iterator[Any]]
        val qsFields = fieldNames.zip(fieldValues).zip(tcInstances).map { case ((name, v), rw) =>
          name -> rw.write(s"$path.$name", v)
        }
        QueryStringData.Obj(qsFields.toMap)

      override def parse(path: String, qsData: QueryStringData): T = qsData match {
        case QueryStringData.Obj(fields) =>
          val fieldMap = fields.toMap
          val parsedValues = fieldNames.zip(tcInstances).map { case (name, rw) =>
            fieldMap.get(name) match {
              case Some(jv) => rw.parse(s"$path.$name", jv)
              case None =>
                rw.default.getOrElse(throw QuersonException(s"Missing field '$name' at path '$path'"))
            }
          }
          val tupleValue = Tuple.fromArray(parsedValues.toArray)
          withNames(tupleValue).asInstanceOf[T]
        case _ =>
          throw QuersonException(s"Expected object at path '$path', found: $qsData")
      }

      override def parseFlat(qsMap: QueryStringMap): Option[T] = {
        if !qsMap.keysIterator.forall(isFlatKey) then None
        else {
          val parsedValues = fieldNames.zip(tcInstances).map { case (name, rw) =>
            qsMap.get(name) match {
              case Some(values) => rw.parseValues(s".$name", values)
              case None =>
                rw.default.getOrElse(throw QuersonException(s"Missing field '$name' at path ''"))
            }
          }
          val tupleValue = Tuple.fromArray(parsedValues.toArray)
          Some(withNames(tupleValue).asInstanceOf[T])
        }
      }
    }

}
