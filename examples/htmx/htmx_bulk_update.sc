//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// https://four.htmx.org/patterns/bulk-actions/


import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.formson.FormDataRW

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.ContactsViewPage(currentContacts))
  case PUT -> Path("activate") =>
    val formData = Request.current.bodyForm[ContactIdsForm]
    currentContacts = currentContacts.map { contact =>
      if formData.ids(contact.id) then contact.copy(active = true) else contact
    }
    Response.withBody(views.contactsRows(currentContacts, AffectedContacts(formData.ids, true)))
  case PUT -> Path("deactivate") =>
    val formData = Request.current.bodyForm[ContactIdsForm]
    currentContacts = currentContacts.map { contact =>
      if formData.ids(contact.id) then contact.copy(active = false) else contact
    }
    Response.withBody(views.contactsRows(currentContacts, AffectedContacts(formData.ids, false)))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

object views {

  def ContactsViewPage(contacts: Seq[Contact]) = createPage(
    html"""
    <div>
        <h1>Bulk Updating example</h1>
        <div hx-include:inherited="#checked-contacts" hx-target:inherited="#tbody">
            <button hx-put="/activate">Activate</button>
            <button hx-put="/deactivate">Deactivate</button>
        </div>
        <form id="checked-contacts">
            <table>
                <thead>
                    <tr>
                        <th></th>
                        <th>Name</th>
                        <th>Email</th>
                        <th>Status</th>
                    </tr>
                </thead>
                <tbody id="tbody">
                    ${contactsRows(contacts, AffectedContacts(Set.empty, false))}
                </tbody>
            </table>
        </form>
    </div>
    """,
    inlineStyle = """
      tr.deactivate td {
        animation: deactivated 1.2s;
      }
      tr.activate td {
        animation: activated 1.2s;
      }
      @keyframes deactivated {
        from { background: lightcoral; }
      }
      @keyframes activated {
        from { background: darkseagreen; }
      }
    """
  )

  def contactsRows(contacts: Seq[Contact], affectedContacts: AffectedContacts): Html =
    val contactsHtml = contacts
      .map { contact =>
        val affectedClass = if affectedContacts.activated then "activate" else "deactivate"
        html"""
        <tr ${Option.when(affectedContacts.ids(contact.id))(html"class=${affectedClass}")}>
            <td><input name="ids" value="${contact.id}" type="checkbox"></td>
            <td>${contact.name}</td>
            <td>${contact.email}</td>
            <td>${if contact.active then "Active" else "Inactive"}</td>
        </tr>
        """
      }
    html"${contactsHtml}"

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

case class Contact(id: Int, name: String, email: String, active: Boolean)

var currentContacts = Seq(
  Contact(1, "Joe Smith", "joe@smith.org", true),
  Contact(2, "Angie MacDowell", "angie@macdowell.org", true),
  Contact(3, "Fuqua Tarkenton", "fuqua@tarkenton.org", true),
  Contact(4, "Kim Yee", "kim@yee.org", false)
)

case class ContactIdsForm(ids: Set[Int]) derives FormDataRW

case class AffectedContacts(ids: Set[Int], activated: Boolean)
