//> using test.dep com.softwaremill.sttp.client4::core::4.0.13
//> using test.dep org.scalameta::munit::1.2.1

import sttp.client4.quick.*
import ba.sake.tupson.*

class CarsApiSuite extends munit.FunSuite:

  // every test gets its own server on a free port
  val serverFixture = FunFixture[String](
    setup = { _ =>
      val server = carsServer(port = 0)
      server.start()
      stopServer = () => server.stop()
      s"http://127.0.0.1:${server.port}"
    },
    teardown = { _ => stopServer() }
  )
  private var stopServer: () => Unit = () => ()

  serverFixture.test("create and get cars") { baseUrl =>
    val car = Car("Mercedes", "ML350", 1)

    val empty = quickRequest.get(uri"$baseUrl/cars").send()
    assertEquals(empty.code.code, 200)
    assertEquals(empty.body.parseJson[Seq[Car]], Seq.empty)

    val created = quickRequest.post(uri"$baseUrl/cars").body(car.toJson()).send()
    assertEquals(created.code.code, 200)

    val found = quickRequest.get(uri"$baseUrl/cars/Mercedes").send()
    assertEquals(found.headers("content-type"), Seq("application/json; charset=utf-8"))
    assertEquals(found.body.parseJson[Seq[Car]], Seq(car))
  }

  serverFixture.test("reject an invalid car") { baseUrl =>
    val res = quickRequest.post(uri"$baseUrl/cars").body("""{"brand": "Mercedes"}""").send()
    assertEquals(res.code.code, 400)
    assert(res.body.contains("$.model"), res.body)
  }
