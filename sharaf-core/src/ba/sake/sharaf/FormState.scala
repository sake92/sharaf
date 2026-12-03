package ba.sake.sharaf

import ba.sake.formson.*
import ba.sake.validson.*

/** A submitted (or prefilled) HTML form: the values as the user typed them, and the errors for each field.
  *
  * Use it to render a form again after a failed submit, without losing what the user typed. Look fields up by their
  * input `name`; `address[street]` and `address.street` name the same field, and so do `tags[0]` and `tags.0`.
  *
  * @param value
  *   the parsed form, `Some` only when parsing and validation succeeded
  * @param errors
  *   every error, with the field it belongs to
  */
final class FormState[T] private (
    fieldValues: Map[String, Seq[String]],
    val value: Option[T],
    val errors: Seq[(field: String, message: String)]
) {

  def isValid: Boolean = value.isDefined

  /** The first submitted value of the field, or `""`. Uploaded files have no value. */
  def valueOf(field: String): String =
    valuesOf(field).headOption.getOrElse("")

  /** Every submitted value of the field, e.g. for checkboxes and multi-selects. */
  def valuesOf(field: String): Seq[String] =
    fieldValues.getOrElse(FormState.fieldKey(field), Seq.empty)

  /** The error messages of the field. */
  def errorsOf(field: String): Seq[String] = {
    val key = FormState.fieldKey(field)
    errors.collect { case error if FormState.fieldKey(error.field) == key => error.message }
  }

  def hasErrors(field: String): Boolean =
    errorsOf(field).nonEmpty

  override def toString: String = s"FormState(value=$value, errors=$errors)"
}

object FormState {

  /** A form with no values and no errors, e.g. for the first render. */
  def empty[T]: FormState[T] =
    new FormState(Map.empty, None, Seq.empty)

  /** A form prefilled from `value`, e.g. to edit an existing record. */
  def filled[T: FormDataRW](value: T): FormState[T] =
    new FormState(fieldValues(value.toFormDataMap()), Some(value), Seq.empty)

  /** Parses and validates `data`. Parsing errors (a missing field, a number that does not parse) and validation errors
    * both become field errors. Malformed keys still throw a [[ba.sake.formson.FormsonException]].
    */
  def parse[T: FormDataRW: Validator](data: FormDataMap): FormState[T] = {
    val values = fieldValues(data)
    try {
      val parsed = data.parseFormDataMap[T]
      parsed.validate match {
        case Seq()  => new FormState(values, Some(parsed), Seq.empty)
        case errors => new FormState(values, None, errors.map(e => (field = fieldName(e.path), message = e.msg)))
      }
    } catch {
      case e: ParsingException =>
        new FormState(values, None, e.errors.map(e => (field = fieldName(e.path), message = e.msg)))
    }
  }

  private def fieldValues(data: FormDataMap): Map[String, Seq[String]] =
    data.toSeq
      .groupMapReduce((key, _) => fieldKey(key))((_, values) => values.collect { case FormValue.Str(v) => v })(
        _.appendedAll(_)
      )

  /** Error paths start with `$.` (validson) or `.` (formson); input names do not. */
  private def fieldName(path: String): String =
    path.stripPrefix("$").stripPrefix(".")

  /** `a[b][0]`, `a.b.0`, `a[b].0` and `a[b][]` all become `a.b.0` (the last one `a.b`). */
  private[sharaf] def fieldKey(field: String): String =
    fieldName(field).split("[.\\[\\]]").filter(_.nonEmpty).mkString(".")
}
