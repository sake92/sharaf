---
layout: tutorial.html
title: HTML
description: Sharaf Tutorial HTML
---

# {{ page.title }}

You can make an HTML snippet by using the `html""` interpolator.
Then you return it directly in the `Response.withBody()`.

Let's make a simple HTML page that greets the user.  
Create a file `html.sc` and paste this code into it:

<!-- example:start examples/scala-cli/html.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.25.0

import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)
  case GET -> Path("hello", name) =>
    Response.withBody(HelloView(name))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

def IndexView =
  html"""
    <!DOCTYPE html>
    <html lang="en">
    <body>
    <div>
        <p>Welcome!</p>
        <a href="/hello/Bob">Hello world</a>
    </div>
    </body>
    </html>
  """

def HelloView(name: String) =
  html"""
    <!DOCTYPE html>
    <html lang="en">
    <body>
    <div>
        Hello <b>${name}</b>!
    </div>
    </body>
    </html>
  """
```
<!-- example:end -->

and run it like this:
```sh
scala html.sc 
```

Go to http://localhost:8181  
to see how it works.

## Escaping

Values interpolated into `html""` are HTML-escaped, so `<script>` from a user becomes harmless text.
Nested `Html` is kept as is, which is how you compose views.
`Option`s, collections and arrays display their elements, and `None` displays nothing.  
Use `Html(text)` to include a trusted string without escaping.

There is also an `xml""` interpolator, served as `application/xml`, e.g. for RSS feeds and sitemaps.

## Your own format

Both interpolators are built on `ba.sake.sharaf.html.Format`.
Implement it to get an interpolator with your own escaping rules,
and Sharaf can send it as a response body:

```scala
import scala.collection.immutable
import ba.sake.sharaf.html.{BufferedContent, Format}

class Css(elements: immutable.Seq[Css], text: String) extends BufferedContent[Css](elements, text):
  def contentType = "text/css"

object CssFormat extends Format[Css]:
  def raw(text: String) = Css(Nil, text)
  def escape(text: String) = Css(Nil, text.filter(c => c.isLetterOrDigit || c == '-' || c == '#'))
  val empty = raw("")
  def fill(elements: immutable.Seq[Css]) = Css(elements, "")

extension (sc: StringContext) def css(args: Any*): Css = CssFormat.interpolate(sc, args)

val color = "#ff0000"
Response.withBody(css"h1 { color: $color; }")
```
