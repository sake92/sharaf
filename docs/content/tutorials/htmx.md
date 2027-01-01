---
layout: tutorial.html
title: HTMX
description: Sharaf Tutorial HTMX
---

# {{ page.title }}

[HTMX](https://htmx.org/) is an incredibly simple, HTML-first library.
Instead of going through HTML->JS->JSON-API loop/mess, you can go directly HTML->HTML-API.  
Basically you just return HTML snippets that get included where you want in your page.

You can find lots of examples in [examples/htmx]({{site.data.project.gh.sourcesUrl}}/examples/htmx) folder.  
They use htmx 4. If you are coming from htmx 2, see [Upgrading from htmx 2](#upgrading-from-htmx-2) below.

---

Let's make a simple page that triggers a POST request to fetch a HTML snippet.  
Create a file `htmx_load_snippet.sc` and paste this code into it:

<!-- example:start examples/htmx/htmx_load_snippet.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)
  case POST -> Path("html-snippet") =>
    Response.withBody:
      html"""
        <div>
        <b>WOW, it works! 😲</b>
        <div>Look ma, no JS! 😎</div>
        </div>
      """

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

def IndexView =
  html"""
    <!DOCTYPE html>
    <html>
    <head>
      <script src="https://unpkg.com/htmx.org@4.0.2"></script>
    </head>
    <body>
      <button hx-post="/html-snippet" hx-swap="outerHTML">Click here!</button>
    </body>
    </html>
  """
```
<!-- example:end -->

and run it like this:
```sh
scala htmx_load_snippet.sc 
```

Go to [http://localhost:8181](http://localhost:8181)  
to see how it works.

## Fragment or full page from the same URL

A URL can return just a fragment for htmx requests and the full page otherwise, e.g. for a link that works with and
without htmx. `Request.current.isHtmxPartial` tells them apart:

```scala
import ba.sake.sharaf.htmx.*

case GET -> Path("customers") =>
  val customers = customerRepo.findAll()
  val body = if Request.current.isHtmxPartial then CustomerRows(customers) else CustomersPage(customers)
  Response.withBody(body).settingHeader("Vary", "HX-Request, HX-Request-Type")
```

Do not use `isHtmx` for this. Links with `hx-boost` are htmx requests too, but they replace the whole `<body>`, so they
need the full page. htmx 4 marks such requests with `HX-Request-Type: full`.

Send the `Vary` header with such responses. Without it, the browser can cache the fragment under the page's URL and
show the fragment alone, without the page around it. Use `htmxTarget` to get the id of the element the response will
be swapped into.

## Show validation errors

htmx 4 swaps error responses too, except `204` and `304`. So you can answer an invalid form with a `422` and HTML, and
choose its place with `hx-status`:

```scala
html"""
  <form hx-post="/contacts" hx-swap="outerHTML" hx-status:422="target:#error swap:innerHTML">
    <input name="email">
    <div id="error"></div>
  </form>
"""
```

```scala
Response.withBody(html"That email is already taken").withStatus(StatusCode.UnprocessableEntity)
```

This also means that an unexpected `500` page or JSON error is put into the target. Add `hx-status:5xx="swap:none"` to
an element to prevent it, or set `noSwap` for the whole page:

```html
<meta name="htmx-config" content='{"noSwap": [204, 304, "5xx"]}'>
```

## Update several places at once

Wrap extra fragments in `<hx-partial>`, each with its own target. The rest of the response goes to the usual target:

```scala
html"""
  ${contactForm}
  <hx-partial hx-target="#contacts" hx-swap="beforeend"><li>${email}</li></hx-partial>
  <hx-partial hx-target="#count">${count}</hx-partial>
"""
```

See the [full example]({{site.data.project.gh.sourcesUrl}}/examples/htmx/htmx_form_status_partials.sc) for both.

## Upgrading from htmx 2

Sharaf's helpers work with both versions. These changes affect most applications:

- attributes on a parent element apply to its children only with `:inherited`, e.g. `hx-target:inherited="this"`.
  Check `hx-headers` with a [CSRF token](/howtos/security.html) first, its requests get rejected without it
- error responses are swapped, see above
- the Back button always requests the page from the server, there is no local history cache. So a URL that you push into
  the history must return the full page when it is opened directly
- extensions come with htmx, in `dist/ext/`, and `hx-ext` is gone. `hx-prompt` is now an extension
- `HX-Trigger-Name` is not sent, so `htmxTriggerName` is always empty
- `HX-Trigger-After-Swap` and `HX-Trigger-After-Settle` are ignored, use `HX-Trigger`
- `.htmx-added` and `.htmx-settling` often no longer start CSS transitions. Use
  [`@starting-style`](https://developer.mozilla.org/en-US/docs/Web/CSS/@starting-style) for new elements, or
  `hx-swap="outerMorph"` to update an element in place
- there are no upload progress events

The [htmx 4 changes](https://four.htmx.org/docs/whats-new-in-htmx-4/) page has the full list.
