package ba.sake.sharaf.routing

import ba.sake.querson.*
import ba.sake.sharaf.*
import TypedPath.*

class TypedPathTest extends munit.FunSuite {

  import TypedPathTest.*

  private val routes = Routes {
    case GET -> Home()                => Response.withBody("home")
    case GET -> Customers()           => Response.withBody("all")
    case GET -> Search(query)         => Response.withBody(s"search ${query.q} ${query.page}")
    case GET -> ShowCustomer(id)      => Response.withBody(s"customer ${id + 1}")
    case POST -> CustomerTab(id, q)   => Response.withBody(s"tab $id ${q.tab}")
    case GET -> Order(id, orderId)    => Response.withBody(s"order $id $orderId")
    case GET -> OrderItems(_, o, q)   => Response.withBody(s"items $o ${q.tab}")
    case GET -> Named(a, b, c, query) => Response.withBody(s"named ${a + b + c} ${query.tab}")
    case GET -> Three(a, b, c)        => Response.withBody(s"three ${a * b * c}")
  }

  private def call(method: HttpMethod, url: String): String = {
    val (pathPart, queryPart) = url.indexOf('?') match {
      case -1 => (url, "")
      case i  => (url.substring(0, i), url.substring(i + 1))
    }
    val request = new Request {
      def headers: Map[HttpString, Seq[String]] = Map.empty
      def rawPath: String = pathPart
      def queryParamsRaw: Map[String, Seq[String]] = UrlEncoded.query(queryPart)
    }
    val context = RequestContext((method = method, path = RequestDecoding.path(pathPart)), request)
    val response = SharafHandler.exceptions(SharafHandler.routes(routes)).handle(context)
    if response.status.code != 200 then s"${response.status.code}"
    else response.body.map(_.toString).getOrElse("")
  }

  test("URLs are built from the typed paths") {
    assertEquals(Home.url, "/")
    assertEquals(Customers.url, "/customers")
    assertEquals(ShowCustomer.url(42), "/customers/42")
    assertEquals(Order.url((id = 1, orderId = "a b/č")), "/customers/1/orders/a%20b%2F%C4%8D")
    assertEquals(Search.url(SearchQuery("džemal", 2)), "/customers/search?q=d%C5%BEemal&page=2")
    assertEquals(CustomerTab.url((id = 7, query = TabQuery("orders"))), "/customers/7?tab=orders")
    assertEquals(RootSearch.url(SearchQuery("x")), "/?q=x&page=1")
    assertEquals(Named.url((a = 1, b = 2, c = 3, query = TabQuery())), "/x/1/2/3/y?tab=info")
    assertEquals(OrderItems.url((id = 1, orderId = "o1", query = TabQuery("x"))), "/customers/1/orders/o1/items?tab=x")
  }

  test("built URLs route back to the same values") {
    assertEquals(call(GET, Home.url), "home")
    assertEquals(call(GET, Customers.url), "all")
    assertEquals(call(GET, ShowCustomer.url(42)), "customer 43")
    assertEquals(call(GET, Order.url((id = 1, orderId = "a b/č"))), "order 1 a b/č")
    assertEquals(call(GET, Search.url(SearchQuery("džemal", 2))), "search džemal 2")
    assertEquals(call(POST, CustomerTab.url((id = 7, query = TabQuery("orders")))), "tab 7 orders")
    assertEquals(call(GET, OrderItems.url((id = 1, orderId = "o1", query = TabQuery("x")))), "items o1 x")
    assertEquals(call(GET, Named.url((a = 1, b = 2, c = 3, query = TabQuery("t")))), "named 6 t")
    assertEquals(call(GET, Three.url((a = 2, b = 3, c = 4))), "three 24")
  }

  test("query defaults apply, mismatches are 404, bad values are 400") {
    assertEquals(call(GET, "/customers/search"), "search  1")
    assertEquals(call(GET, "/customers/abc"), "404")
    assertEquals(call(GET, "/customers/1/2"), "404")
    assertEquals(call(GET, "/customers/search?page=abc"), "400")
  }

  test("wrong links and paths do not compile") {
    assert(compileErrors("ShowCustomer.url(\"42\")").nonEmpty)
    assert(compileErrors("Order.url((id = 1, order = \"x\"))").nonEmpty)
    assert(compileErrors("Order.url((id = 1))").nonEmpty)
    assert(compileErrors("CustomerTab.url((id = 1, query = SearchQuery()))").nonEmpty)
    assert(compileErrors("Search ? query[TabQuery]").nonEmpty, "a second query")
    assert(compileErrors("Search / \"more\"").nonEmpty, "a segment after the query")
    assert(compileErrors("root / \"a\" ? query[TabQuery] ? query[TabQuery]").nonEmpty)
  }

  test("literal segments must be single, non-empty segments") {
    intercept[IllegalArgumentException](root / "a/b")
    intercept[IllegalArgumentException](root / "")
  }
}

object TypedPathTest {
  case class SearchQuery(q: String = "", page: Int = 1) derives QueryStringRW
  case class TabQuery(tab: String = "info") derives QueryStringRW

  val Home = root
  val Customers = root / "customers"
  val Search = root / "customers" / "search" ? query[SearchQuery]
  val ShowCustomer = root / "customers" / param[Int]("id")
  val CustomerTab = root / "customers" / param[Int]("id") ? query[TabQuery]
  val Order = root / "customers" / param[Int]("id") / "orders" / param[String]("orderId")
  val OrderItems = root / "customers" / param[Int]("id") / "orders" / param[String]("orderId") / "items" ? query[TabQuery]
  val Three = root / param[Int]("a") / param[Int]("b") / param[Int]("c")
  val RootSearch = root ? query[SearchQuery]
  val Named = root / "x" / param[Int]("a") / param[Int]("b") / param[Int]("c") / "y" ? query[TabQuery]
}
