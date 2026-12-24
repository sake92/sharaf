---
layout: tutorial.html
title: Forms
description: Sharaf Tutorial Forms
---

# {{ page.title }}

Form data can be extracted with `Request.current.bodyForm[MyData]`.  
The `MyData` needs to have a `FormDataRW` given instance.

Create a file `form_handling.sc` and paste this code into it:

<!-- example:start examples/scala-cli/form_handling.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.formson.FormDataRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(ContactUsView)
  case POST -> Path("handle-form") =>
    case class ContactUsForm(fullName: String, email: String) derives FormDataRW
    val formData = Request.current.bodyForm[ContactUsForm]
    Response.withBody(s"Got form data: ${formData}")

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

def ContactUsView =
  html"""
    <!DOCTYPE html>
    <html>
    <body>
        <form action="/handle-form" method="POST">
            <div>
                <label>Full Name: <input type="text" name="fullName" autofocus></label>
            </div>
            <div>
                <label>Email: <input type="email" name="email"></label>
            </div>
            <input type="submit" value="Submit">
        </form>
    </body>
    </html>
  """
```
<!-- example:end -->

Then run it like this:
```sh
scala form_handling.sc 
```

Now go to [http://localhost:8181](http://localhost:8181)
and fill in the page with some data.

When you click the "Submit" button you will see a response like this:
```
Got form data: ContactUsForm(Bob,bob@example.com)
```

## Show the form again with errors

`bodyForm` and `bodyFormValidated` throw on invalid input, which suits APIs. For an HTML form you usually want to
show the same form again, with what the user typed and a message next to each wrong field.
`Request.current.bodyFormState[T]` does that: it returns a `FormState[T]` instead of throwing.

```scala
import sttp.model.StatusCode
import ba.sake.formson.FormDataRW
import ba.sake.validson.Validator
import ba.sake.sharaf.{*, given}

case class SignupForm(name: String, age: Int) derives FormDataRW
object SignupForm:
  given Validator[SignupForm] = Validator.derived[SignupForm].minLength(_.name, 2).positive(_.age)

val routes = Routes:
  case GET -> Path("signup") =>
    Response.withBody(SignupView(FormState.empty))
  case POST -> Path("signup") =>
    val form = Request.current.bodyFormState[SignupForm]
    form.value match
      case Some(signup) => Response.redirect("/welcome")
      case None         => Response.withBody(SignupView(form)).withStatus(StatusCode.UnprocessableEntity)

def SignupView(form: FormState[SignupForm]) =
  def field(name: String, label: String) =
    html"""
      <label>${label} <input name="${name}" value="${form.valueOf(name)}"></label>
      ${form.errorsOf(name).map(e => html"<small>${e}</small>")}
    """
  html"""
    <form action="/signup" method="POST">
      ${field("name", "Name")}
      ${field("age", "Age")}
      <input type="submit" value="Sign up">
    </form>
  """
```

- `value` is `Some` only when the form parsed and passed validation.
- `valueOf(field)` / `valuesOf(field)` return the submitted text, even when it did not parse (e.g. `age=abc`).
- `errorsOf(field)` returns the messages of parsing errors (missing field, not a number) and validation errors.
- Fields are named like the inputs: `address[street]` or `address.street`, `tags[0]` or `tags.0`.
- `FormState.filled(value)` prefills a form from an existing value, e.g. to edit a record.

In an app with sessions, also add a hidden `_csrf` field with `Csrf.token` to every form and wrap the routes with
`SharafHandler.csrf`; see [protect browser forms](/howtos/security.html#protect-browser-forms).

## Confirm a successful submit

After a successful POST, redirect instead of rendering a page, so a browser refresh does not submit the form again.
To tell the user what happened on the page you redirect to, set a `Flash` message. It is shown once:

```scala
case POST -> Path("signup") =>
  val form = Request.current.bodyFormState[SignupForm]
  form.value match
    case Some(signup) =>
      users.create(signup)
      Flash.set("success", s"Welcome, ${signup.name}!")
      Response.redirect("/welcome")
    case None => Response.withBody(SignupView(form)).withStatus(StatusCode.UnprocessableEntity)

case GET -> Path("welcome") =>
  Response.withBody(WelcomeView(Flash.get("success")))
```

Flash messages are stored in the session, so wrap your handler with `SharafHandler.sessions`. A message stays until
a request reads it with `Flash.get` or `Flash.all`. That request can read it any number of times, and it is deleted when
the request ends. Requests that do not read flash, such as an htmx poll, leave it alone. Read flash in your page layout,
so the next page the user sees shows it.

The [request reference](/reference/request.html) lists the supported form parsing types.
The [forms how-to](/howtos/forms.html) covers comma-separated values, shared fields, unknown fields and enums.
Parsing is done by [Formson](https://github.com/sake92/formson), which you can also use on its own.
