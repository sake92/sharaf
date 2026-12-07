package fullstack

import java.nio.file.Path
import scala.compiletime.uninitialized
import sttp.model.*
import sttp.client4.quick.*

class FullstackSuite extends munit.FunSuite {

  override def munitFixtures = List(moduleFixture)

  test("Customer can be created") {

    val module = moduleFixture()

    val exampleFile = Path.of(getClass.getClassLoader.getResource("example.txt").toURI())

    val reqBody = customerFormParts("Džemal", exampleFile, Seq("hobby1", "hobby2"))
    val res = quickRequest.post(uri"${module.baseUrl}/form-submit").multipartBody(reqBody).send()

    assertEquals(res.code, StatusCode.Ok)
    val resBody = res.body
    // this tests utf-8 encoding too :)
    assert(resBody.contains("Džemal"), "Result does not contain input name")
    assert(resBody.contains("This is a text file :)"), "Result does not contain input file")
  }

  test("Invalid form is shown again with the submitted values and errors") {

    val module = moduleFixture()

    val exampleFile = Path.of(getClass.getClassLoader.getResource("example.txt").toURI())

    val reqBody = customerFormParts("D", exampleFile, Seq("hobby1", "hobby2"))
    val res = quickRequest.post(uri"${module.baseUrl}/form-submit").multipartBody(reqBody).send()

    assertEquals(res.code, StatusCode.UnprocessableEntity)
    val resBody = res.body
    assert(resBody.contains("""name="name" value="D""""), "Name input does not keep the submitted value")
    assert(resBody.contains("""name="hobbies[1]" value="hobby2""""), "Hobby inputs do not keep the submitted values")
    assert(resBody.contains("""class="card warn""""), "Name error is not shown")
  }

  /** The multipart body the HTML form sends, with inputs named as `CreateCustomerForm` reads them. */
  private def customerFormParts(name: String, file: Path, hobbies: Seq[String]) =
    Seq(multipart("name", name), multipartFile("file", file.toFile)).appendedAll(
      hobbies.zipWithIndex.map((hobby, i) => multipart(s"hobbies[$i]", hobby))
    )

  val moduleFixture = new Fixture[FullstackModule]("FullstackModule") {
    private var module: FullstackModule = uninitialized

    def apply() = module

    override def beforeEach(context: BeforeEach): Unit =
      module = FullstackModule(0)
      module.server.start()
    override def afterEach(context: AfterEach): Unit =
      module.server.stop()
  }

}
