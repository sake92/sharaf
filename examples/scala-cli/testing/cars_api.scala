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
