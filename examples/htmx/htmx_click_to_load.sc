//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// https://four.htmx.org/patterns/click-to-load/

import java.util.UUID

import ba.sake.querson.QueryStringRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val PageSize = 5

val allContacts = Seq.fill(100)(Contact.create())

val routes = Routes:
  case GET -> Path() =>
    val contactsSlice = allContacts.take(PageSize)
    Response.withBody(views.ContactsViewPage(contactsSlice, 0))
  case GET -> Path("contacts") =>
    Thread.sleep(500) // simulate slow backend :)
    case class PageQP(page: Int) derives QueryStringRW
    val qp = Request.current.queryParams[PageQP]
    val contactsSlice = allContacts.slice(qp.page * PageSize, qp.page * PageSize + PageSize)
    Response.withBody(views.contactsRowsWithButton(contactsSlice, qp.page))

PotatehSharafServer(
  routes,
  host = "localhost",
  port = 8181,
  notFoundHandler = SharafHandler.classpathResources("public")
).start()

println("Server started at http://localhost:8181")

case class Contact(id: String, name: String, email: String)
object Contact:
  def create(): Contact =
    val id = UUID.randomUUID().toString
    Contact(id, "Agent Smith", s"agent_smith_${id.take(8)}@example.com")

object views {

  def ContactsViewPage(contacts: Seq[Contact], page: Int) = createPage(
    html"""
    <div>
        <h1>Click to Load example</h1>
        <table>
            <thead>
            <tr>
                <th>ID</th>
                <th>Name</th>
                <th>Email</th>
            </tr>
            </thead>
            <tbody>
                ${contactsRowsWithButton(contacts, page)}
            </tbody>
        </table>
    </div>
    """
  )

  def contactsRowsWithButton(contacts: Seq[Contact], page: Int) = {
    val contactsHtml = contacts.map { contact =>
      html"""
      <tr>
        <td>${contact.id}</td>
        <td>${contact.name}</td>
        <td>${contact.email}</td>
      </tr>
      """
    }
    html"""
    ${contactsHtml}
    <tr id="replaceMe">
      <td colspan="3">
        <button hx-get="/contacts/?page=${page + 1}" hx-target="#replaceMe" hx-swap="outerHTML">
          Load More Agents...
          <img src="/img/bars.svg" class="htmx-indicator" alt="Loading...">
        </button>
      </td>
    """
  }

  private def createPage(bodyContent: Html, inlineStyle: String = "") =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
        <style>
        ${inlineStyle}
        </style>
    </head>
    <body>
    ${bodyContent}
    </body>
    </html>
    """

}
