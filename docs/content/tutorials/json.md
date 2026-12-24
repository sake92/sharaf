---
layout: tutorial.html
title: JSON
description: Sharaf Tutorial JSON
---

# {{ page.title }}

Let's make a simple JSON API in scala-cli.  
Create a file `json_api.sc` and paste this code into it:

<!-- example:start examples/scala-cli/json_api.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.tupson.JsonRW
import ba.sake.sharaf.*
import ba.sake.sharaf.potateh.PotatehSharafServer

case class Car(brand: String, model: String, quantity: Int) derives JsonRW

object CarsDb {
  var db: Seq[Car] = Seq()
  def findAll(): Seq[Car] = db
  def findByBrand(brand: String): Seq[Car] = db.filter(_.brand == brand)
  def add(car: Car): Unit = db = db.appended(car)
}

val routes = Routes:
  case GET -> Path("cars") =>
    Response.withBody(CarsDb.findAll())

  case GET -> Path("cars", brand) =>
    val res = CarsDb.findByBrand(brand)
    Response.withBody(res)

  case POST -> Path("cars") =>
    val reqBody = Request.current.bodyJson[Car]
    CarsDb.add(reqBody)
    Response.withBody(reqBody)

PotatehSharafServer(routes, host = "localhost", port = 8181, exceptionMapper = ExceptionMapper.json).start()

println("Server started at http://localhost:8181")
```
<!-- example:end -->

and run it like this:
```sh
scala json_api.sc 
```

Then try the following requests:
```sh
# get all cars
curl http://localhost:8181/cars

# add a car
curl --request POST \
    --url http://localhost:8181/cars \
    --data '{
    "brand": "Mercedes",
    "model": "ML350",
    "quantity": 1
    }'

# get cars by brand
curl http://localhost:8181/cars/Mercedes
```

## How does it work?

- `Car` has `derives JsonRW`, so Sharaf can read it from JSON and write it as JSON.
- `CarsDb` keeps the data in a `var`. Don't do this in real projects.
- `GET /cars` returns all cars, and `GET /cars/{brand}` only the cars of one brand.
- `POST /cars` reads the JSON body of the request with `bodyJson[Car]`, and adds the car.
- `ExceptionMapper.json` returns errors as JSON too, for example when the body is not a valid car.

The [JSON how-to](/howtos/json.html) covers optional fields, enums, custom types and errors.
