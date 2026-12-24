---
layout: howto.html
title: Paging and Filtering
description: Sharaf How To Page and Filter a List
---

# {{ page.title }}

This example lists products from a database, with a search field and links to the previous and next page. It uses an
in-memory H2 database, so there is nothing to set up.

Create a file `paging.sc` and paste this code into it:

<!-- example:start examples/scala-cli/paging.sc -->
```scala
//> using scala 3.9.0
//> using dep com.h2database:h2:2.4.240
//> using dep ba.sake::sharaf-potateh:0.26.0
//> using dep ba.sake::squery:0.12.0

import ba.sake.querson.{QueryStringRW, flatten}
import ba.sake.squery.{*, given}
import ba.sake.validson.Validator
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.TypedPath.*
import ba.sake.sharaf.potateh.PotatehSharafServer

case class Paging(page: Int = 1, size: Int = 10) derives QueryStringRW:
  def offset: Long = (page - 1L) * size
object Paging:
  given Validator[Paging] = Validator.derived[Paging].min(_.page, 1).between(_.size, 1, 100)

case class ProductQuery(q: String = "", @flatten paging: Paging = Paging()) derives QueryStringRW:
  def withPage(page: Int): ProductQuery = copy(paging = paging.copy(page = page))
object ProductQuery:
  given Validator[ProductQuery] = Validator.derived[ProductQuery]

val Products = root / "products" ? query[ProductQuery]

val ds = org.h2.jdbcx.JdbcDataSource()
ds.setUrl("jdbc:h2:mem:paging;DB_CLOSE_DELAY=-1")
val ctx = new SqueryContext(ds)
ctx.runTransaction {
  sql"CREATE TABLE products(id INT PRIMARY KEY, name VARCHAR NOT NULL)".update()
  for id <- 1 to 95 do
    val name = if id % 2 == 0 then s"Red pen $id" else s"Blue pen $id"
    sql"INSERT INTO products(id, name) VALUES ($id, $name)".insert()
}

/** The products of one page, and whether there is a next page. */
def findProducts(search: ProductQuery): (names: Seq[String], hasNext: Boolean) =
  val limit = search.paging.size + 1 // one more row tells whether there is a next page
  val names = ctx.run {
    sql"""
      SELECT name FROM products
      WHERE LOCATE(LOWER(${search.q}), LOWER(name)) > 0
      ORDER BY id
      LIMIT $limit OFFSET ${search.paging.offset}
    """.readValues[String]()
  }
  (names = names.take(search.paging.size), hasNext = names.size > search.paging.size)

val routes = Routes:
  case GET -> Products(_) => // the path matches; read the query again, with validation
    val search = Request.current.queryParamsValidated[ProductQuery]
    val found = findProducts(search)
    Response.withBody(ProductsView(search, found.names, found.hasNext))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181/products")

def ProductsView(search: ProductQuery, names: Seq[String], hasNext: Boolean) =
  def link(page: Int, text: String) =
    html"""<a href="${Products.url(search.withPage(page))}">${text}</a>"""
  val page = search.paging.page
  val previousLink = Option.when(page > 1)(link(page - 1, "Previous"))
  val nextLink = Option.when(hasNext)(link(page + 1, "Next"))
  html"""
    <!DOCTYPE html>
    <html>
    <body>
      <form action="/products">
        <input name="q" value="${search.q}">
        <button>Search</button>
      </form>
      <ul>${names.map(name => html"<li>${name}</li>")}</ul>
      ${previousLink} ${nextLink}
    </body>
    </html>
  """
```
<!-- example:end -->

Run it with `scala paging.sc` and go to [http://localhost:8181/products](http://localhost:8181/products).

## How does it work?

- **`Paging` is reusable.** With `@flatten` its fields are in the URL without a prefix: `?q=red&page=2&size=20`. Add it
  to the query class of every list. See
  [shared query parameters](/howtos/query-params.html#how-to-share-query-parameters-without-a-prefix).
- **The page size has a limit.** `queryParamsValidated` rejects `?size=1000000` with a `422`, so nobody can load the
  whole table with one request.
- **Links keep the search.** `Products.url(...)` writes the whole query, so the next page has the same `q`. The path and
  its parameters are defined once, in `Products`. See
  [links that cannot break](/howtos/routes.html#how-to-build-links-that-cannot-break).
- **There is no count query.** Reading one row more than the page needs tells whether there is a next page. To show
  "page 2 of 10", run a `SELECT COUNT(*)` with the same `WHERE` too.
- **The order is fixed.** Without an `ORDER BY` on a unique column, a row can show up on two pages or on none.

## What if there are many pages?

The database still reads and skips all the rows before `OFFSET`, so far pages of a large table are slow. If users only
go to the next page, continue after the last row they have seen instead:

```scala
sql"SELECT id, name FROM products WHERE id > ${lastSeenId} ORDER BY id LIMIT $limit"
```

To send all rows at once, for an export, see
[stream many JSON values](/howtos/downloads.html#how-to-stream-many-json-values).
