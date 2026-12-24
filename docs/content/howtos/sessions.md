---
layout: howto.html
title: Sessions
description: Sharaf How To Sessions
---

# {{ page.title }}

A session keeps data for one browser between requests. Wrap your handler with `SharafHandler.sessions`,
then use `Session.current` in your routes.

This example counts visits, and logs a user in and out. Create a file `sessions.sc` and paste this code into it:

<!-- example:start examples/scala-cli/sessions.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.formson.FormDataRW
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

case class LoginForm(username: String) derives FormDataRW

val routes = Routes:
  case GET -> Path() =>
    val visits = Session.current.getOpt[Int]("visits").getOrElse(0) + 1
    Session.current.set("visits", visits)
    Response.withBody(HomeView(Session.current.getOpt[String]("username"), visits))

  case POST -> Path("login") =>
    val form = Request.current.bodyForm[LoginForm]
    // check the password here
    Session.current.regenerate()
    Session.current.set("username", form.username)
    Response.redirect("/")

  case POST -> Path("logout") =>
    Session.current.invalidate()
    Response.redirect("/")

// cookies are HTTPS-only by default; turn that off only for local development
val sessionConfig = SessionConfig.default.withSecure(false)

val handler = SharafHandler.sessions(
  SharafHandler.exceptions(SharafHandler.csrf(SharafHandler.routes(routes))),
  config = sessionConfig
)

PotatehSharafServer(handler, host = "localhost", port = 8181).start()

println("Server started at http://localhost:8181")

def HomeView(username: Option[String], visits: Int) =
  val csrfField = html"""<input type="hidden" name="_csrf" value="${Csrf.token}">"""
  val form = username match
    case Some(name) =>
      html"""<form action="/logout" method="POST">${csrfField} Hello ${name}! <button>Log out</button></form>"""
    case None =>
      html"""<form action="/login" method="POST">${csrfField} <input name="username"> <button>Log in</button></form>"""
  html"""
    <!DOCTYPE html>
    <html>
    <body>
      <p>Visits: ${visits}</p>
      ${form}
    </body>
    </html>
  """
```
<!-- example:end -->

Run it with `scala sessions.sc` and go to [http://localhost:8181](http://localhost:8181).

## How to read and write session values?

| Call | Effect |
| --- | --- |
| `Session.current.set("key", value)` | Stores a value of any type with a `JsonRW` |
| `Session.current.getOpt[T]("key")` | `Some(value)`, or `None` when the key is not set |
| `Session.current.get[T]("key")` | The value; throws when the key is not set |
| `Session.current.remove("key")` | Removes one value |
| `Session.current.regenerate()` | Gives the session a new ID and keeps its values |
| `Session.current.invalidate()` | Destroys the session and clears the cookie |

A session is created only when a request stores a value or needs the session ID, so other requests get no cookie.
`Session.current` throws when the handler is not wrapped with `SharafHandler.sessions`.

## How to log a user in and out?

Check the password, call `regenerate()`, and store who the user is. The new ID matters: without it, someone who
planted a session ID in the browser before login could use the logged-in session (session fixation).
Call `invalidate()` to log out.

Protect the forms with `SharafHandler.csrf`, as above; see
[protect browser forms](/howtos/security.html#protect-browser-forms). For password hashing, OAuth2 and JWT, use
`sharaf-pac4j`; see [secure a production application](/howtos/security.html).

## Why is my session lost on every request?

The cookie is `Secure` by default, so browsers send it only over HTTPS. Some make an exception for `localhost`, and
some do not. For local development over plain HTTP use `SessionConfig.default.withSecure(false)`.

## How to change the session settings?

Pass a `SessionConfig` as `config`. These are the defaults:

| Setting | Default |
| --- | --- |
| `withCookieName` | `SESSION` |
| `withCookiePath` | `/` |
| `withMaxAge` | 30 minutes without a request |
| `withAbsoluteTimeout` | 8 hours after the session was created |
| `withSecure` | `true` |
| `withHttpOnly` | `true` |
| `withSameSite` | `Strict` |

## How to keep sessions after a restart?

Sessions are kept in memory by default, so they are lost on restart and not shared between servers. Pass another
`SessionStore` with `store = Some(...)`: `sharaf-jdbc-session` has one for SQL databases, described in
[use a production session store](/howtos/security.html#use-a-production-session-store).
Give the store and the handler the same `SessionConfig`.

To show a message once after a redirect, use [`Flash`](/tutorials/forms.html#confirm-a-successful-submit).
