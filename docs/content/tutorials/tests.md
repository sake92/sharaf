---
layout: tutorial.html
title: Tests
description: Sharaf Tutorial Tests
---

# {{ page.title }}

Tests are essential to any serious software component.  
This example tests an API like the one from the [JSON tutorial](/tutorials/json.html) with MUnit and sttp client4.
The tests start the real server and send it HTTP requests.

Create a folder with two files. The first one, `cars_api.scala`, is the application:
<!-- example:start examples/scala-cli/testing/cars_api.scala -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.tupson.JsonRW
import ba.sake.sharaf.*
import ba.sake.sharaf.potateh.PotatehSharafServer

case class Car(brand: String, model: String, quantity: Int) derives JsonRW

class CarsApi:
  private var db: Seq[Car] = Seq.empty

  val routes = Routes:
    case GET -> Path("cars") =>
      Response.withBody(db)

    case GET -> Path("cars", brand) =>
      Response.withBody(db.filter(_.brand == brand))

    case POST -> Path("cars") =>
      val car = Request.current.bodyJson[Car]
      db = db.appended(car)
      Response.withBody(car)

def carsServer(port: Int): PotatehSharafServer =
  PotatehSharafServer(CarsApi().routes, port = port, exceptionMapper = ExceptionMapper.json)

@main def runCarsApi(): Unit =
  carsServer(port = 8181).start()
  println("Server started at http://localhost:8181")
```
<!-- example:end -->

The routes are in a class, so every test can start with an empty list of cars.
`carsServer` is used by both the application and the tests, so the tests check the same setup that you run.

The second one, `cars_api.test.scala`, has the tests:
<!-- example:start examples/scala-cli/testing/cars_api.test.scala -->
```scala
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
```
<!-- example:end -->

Port `0` lets the operating system choose a free port, and `server.port` returns it after the start.
The tests then never clash with a running application or with each other.

Run the tests from that folder:
```sh
scala test .
```

and the application:
```sh
scala run .
```
