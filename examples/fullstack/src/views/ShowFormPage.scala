package fullstack.views

import ba.sake.sharaf.*
import fullstack.CreateCustomerForm

def ShowFormPage(form: FormState[CreateCustomerForm]) = {
  def textInput(fieldName: String, label: String) = {
    val fieldErrors = form.errorsOf(fieldName)
    html"""
    <label>
    ${label}:
    <input type="text" name="${fieldName}" value="${form.valueOf(fieldName)}" autofocus>
    ${
        if fieldErrors.isEmpty then html""
        else html"""<div class="card warn">${fieldErrors.map(e => html"<div>${e}</div>")}</div>"""
      }
    </label>
    """
  }

  val message =
    if form.errors.isEmpty then html"Hello there!  Please fill in the following form:"
    else html"There were some errors in the form, please fix them:"

  val nameInput = textInput("name", "Name")
  // one input per submitted hobby, at least one
  val hobbyCount = Iterator.from(0).takeWhile(i => form.valuesOf(s"hobbies[$i]").nonEmpty).size.max(1)
  val hobbiesInputs = (0 until hobbyCount).map(idx => textInput(s"hobbies[$idx]", s"Hobby ${idx + 1}"))
  html"""
    <!DOCTYPE html>
    <html>
    <head>
        <title>Home</title>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <link rel="stylesheet" href="/styles/classless.css">
        <script src="https://cdn.jsdelivr.net/npm/htmx.org@2.0.8/dist/htmx.min.js"></script>
        <script src="https://cdn.jsdelivr.net/npm/htmx-ext-sse@2.2.4"></script>
    </head>
    <body hx-ext="sse">
        <div>${message}</div>
        <form action="/form-submit" method="POST" enctype="multipart/form-data">
            ${nameInput}
            ${hobbiesInputs}
            <label>
                File: <input type="file" name="file" accept=".txt,.json,.xml" required>
            </label>
            <input type="submit" value="Submit">
        </form>
        <div sse-connect="/sse-events" sse-swap="message" sse-close="stop" hx-target="this" hx-swap="beforeend"></div>
    </body>
    </html>
  """

}
