package fullstack

import java.nio.file.Path
import ba.sake.formson.*
import ba.sake.validson.*

case class CreateCustomerForm(
    name: String,
    file: Path,
    hobbies: Seq[String]
) derives FormDataRW

object CreateCustomerForm:
  given Validator[CreateCustomerForm] = Validator
    .derived[CreateCustomerForm]
    .notBlank(_.name)
    .minLength(_.name, 2)
