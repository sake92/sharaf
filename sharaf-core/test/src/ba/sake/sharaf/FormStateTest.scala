package ba.sake.sharaf

import scala.collection.immutable.SeqMap
import ba.sake.formson.*
import ba.sake.validson.Validator

class FormStateTest extends munit.FunSuite {

  case class Address(street: String) derives FormDataRW
  object Address:
    given Validator[Address] = Validator.derived[Address].notBlank(_.street)

  case class Signup(name: String, age: Int, address: Address, tags: Seq[String]) derives FormDataRW
  object Signup:
    given Validator[Signup] = Validator
      .derived[Signup]
      .minLength(_.name, 2)
      .positive(_.age)
      .allItems(_.tags, _.nonEmpty, "must not be empty")

  private def data(entries: (String, String)*): FormDataMap =
    SeqMap.from(entries.groupMap(_._1)(e => FormValue.Str(e._2)))

  test("a valid form has its value and no errors") {
    val form = FormState.parse[Signup](
      data("name" -> "Bob", "age" -> "30", "address[street]" -> "Main", "tags[0]" -> "a")
    )
    assertEquals(form.value, Some(Signup("Bob", 30, Address("Main"), Seq("a"))))
    assert(form.isValid)
    assertEquals(form.errors, Seq.empty)
  }

  test("validation errors belong to their fields, and submitted values are kept") {
    val form = FormState.parse[Signup](
      data("name" -> "B", "age" -> "-1", "address[street]" -> " ", "tags[0]" -> "ok", "tags[1]" -> "")
    )
    assertEquals(form.value, None)
    assert(form.errorsOf("name").nonEmpty)
    assert(form.errorsOf("age").nonEmpty)
    assert(form.errorsOf("address[street]").nonEmpty)
    assertEquals(form.errorsOf("address.street"), form.errorsOf("address[street]"))
    // allItems reports on the whole sequence
    assertEquals(form.errorsOf("tags"), Seq("must not be empty"))
    assertEquals(form.errorsOf("tags[]"), Seq("must not be empty"))
    assertEquals(form.errorsOf("tags[1]"), Seq.empty)
    assertEquals(form.valueOf("name"), "B")
    assertEquals(form.valueOf("address.street"), " ")
    assertEquals(form.valueOf("tags[1]"), "")
  }

  test("parsing errors become field errors too") {
    val form = FormState.parse[Signup](data("name" -> "Bob", "age" -> "abc", "tags[0]" -> "a"))
    assertEquals(form.value, None)
    assert(form.hasErrors("age"), form.errors)
    assertEquals(form.valueOf("age"), "abc")
  }

  test("unknown fields have no value and no errors") {
    val form = FormState.parse[Signup](data("name" -> "B"))
    assertEquals(form.valueOf("nope"), "")
    assertEquals(form.errorsOf("nope"), Seq.empty)
  }

  test("repeated keys keep every value") {
    val form = FormState.parse[Signup](data("tags" -> "a", "tags" -> "b"))
    assertEquals(form.valuesOf("tags"), Seq("a", "b"))
    assertEquals(form.valuesOf("tags[]"), Seq("a", "b"))
  }

  test("empty and filled forms") {
    assertEquals(FormState.empty[Signup].valueOf("name"), "")
    val filled = FormState.filled(Signup("Bob", 30, Address("Main"), Seq("a", "b")))
    assertEquals(filled.valueOf("name"), "Bob")
    assertEquals(filled.valueOf("age"), "30")
    assertEquals(filled.valueOf("address[street]"), "Main")
    assertEquals(filled.valueOf("tags[1]"), "b")
    assertEquals(filled.errors, Seq.empty)
  }
}
