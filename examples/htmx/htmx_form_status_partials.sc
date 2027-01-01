//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

// hx-status: https://four.htmx.org/reference/attributes/hx-status/
// <hx-partial>: https://four.htmx.org/docs/whats-new-in-htmx-4/

import ba.sake.formson.FormDataRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer
import sttp.model.StatusCode

var contacts = Seq("joe@smith.org", "angie@macdowell.org")

case class ContactForm(email: String) derives FormDataRW

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(views.ContactsPage(contacts))
  case POST -> Path("contacts") =>
    val email = Request.current.bodyForm[ContactForm].email.trim
    val errorOpt =
      if !email.contains("@") then Some("Please enter a valid email")
      else if contacts.contains(email) then Some("That email is already taken")
      else None
    errorOpt match
      case Some(error) =>
        // htmx 4 swaps error responses too, hx-status:422 in the form says where
        Response.withBody(html"${error}").withStatus(StatusCode.UnprocessableEntity)
      case None =>
        contacts = contacts.appended(email)
        Response.withBody(views.contactAdded(email, contacts.size))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

object views {

  def ContactsPage(contacts: Seq[String]) =
    html"""
    <!DOCTYPE html>
    <html>
    <head>
        <script src="https://unpkg.com/htmx.org@4.0.2"></script>
        <style>
        #error { color: red; }
        </style>
    </head>
    <body>
        <h1>Contacts (<span id="count">${contacts.size}</span>)</h1>
        <ul id="contacts">${contacts.map(contactItem)}</ul>
        ${contactForm}
    </body>
    </html>
    """

  def contactForm =
    html"""
    <form hx-post="/contacts" hx-swap="outerHTML" hx-status:422="target:#error swap:innerHTML">
        <label>Email <input name="email"></label>
        <button>Add</button>
        <div id="error"></div>
    </form>
    """

  /** One response updates three places: an empty form replaces the submitted one, and each partial goes to its target. */
  def contactAdded(email: String, count: Int) =
    html"""
    ${contactForm}
    <hx-partial hx-target="#contacts" hx-swap="beforeend">${contactItem(email)}</hx-partial>
    <hx-partial hx-target="#count">${count}</hx-partial>
    """

  def contactItem(email: String) = html"<li>${email}</li>"

}
