//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// https://four.htmx.org/patterns/delete-in-place/

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

var allContacts = Seq(
  Contact("1", "Angie MacDowell", "angie@macdowell.org"),
  Contact("2", "Fuqua Tarkenton", "fuqua@tarkenton.org"),
  Contact("3", "Kim Yee", "kim@yee.org")
)

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.ContactsViewPage(allContacts))
  case DELETE -> Path("contacts", id) =>
    allContacts = allContacts.filterNot(_.id == id)
    Response.withBody("") // empty string, remove that <tr>

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

case class Contact(id: String, name: String, email: String)

object views {

  def ContactsViewPage(contacts: Seq[Contact]) =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
        <style>
        tr.htmx-swapping td {
            opacity: 0;
            transition: opacity 1s ease-out;
        }
        </style>
    </head>
    <body>
        <div>
            <h1>Delete Row example</h1>
            <table>
                <thead>
                    <tr>
                        <th>Name</th>
                        <th>Email</th>
                        <th></th>
                    </tr>
                </thead>
                <tbody hx-confirm:inherited="Are you sure?" hx-target:inherited="closest tr" hx-swap:inherited="outerHTML swap:1s">
                    ${contactsRows(contacts)}
                </tbody>
            </table>
        </div>
    </body>
    </html>
    """

  def contactsRows(contacts: Seq[Contact]) =
    val contactsHtml = contacts.map { contact =>
      html"""
        <tr>
            <td>${contact.name}</td>
            <td>${contact.email}</td>
            <td>
                <button hx-delete="/contacts/${contact.id}">Delete</button>
            </td>
        </tr>
        """
    }
    html"${contactsHtml}"

}
