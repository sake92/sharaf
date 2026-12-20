---
layout: howto.html
title: Scalatags and Hepek
description: Sharaf How To render HTML with Scalatags or Hepek
---

# {{ page.title }}

Sharaf's built-in `html""` interpolator is covered in the [HTML tutorial](/tutorials/html.html).
If you prefer to write HTML as Scala code, you can use [Scalatags](https://github.com/com-lihaoyi/scalatags)
or [Hepek components](https://github.com/sake92/hepek) instead. Neither needs a Sharaf module.

## Scalatags

Add `com.lihaoyi::scalatags` to your dependencies.
Scalatags tags and `doctype` are `geny.Writable`s with a `text/html` content type,
and Sharaf can send any `geny.Writable`, so you pass them straight to `Response.withBody`.

Hide Sharaf's `html` interpolator when importing, so it doesn't clash with the Scalatags `html` tag:

<!-- example:start examples/scala-cli/html_scalatags.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0
//> using dep com.lihaoyi::scalatags:0.13.1

import scalatags.Text.all.*
import ba.sake.sharaf.{html as _, *}
import ba.sake.sharaf.potateh.PotatehSharafServer

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)
  case GET -> Path("hello", name) =>
    Response.withBody(HelloView(name))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

def IndexView = doctype("html")(
  html(
    p("Welcome!"),
    a(href := "/hello/Bob")("Go to /hello/Bob")
  )
)

def HelloView(name: String) = doctype("html")(
  html(
    p("Welcome!"),
    div("Hello ", b(name), "!")
  )
)
```
<!-- example:end -->

## Hepek

Add `ba.sake::hepek-components` to your dependencies (it brings Scalatags along).
A Hepek `HtmlPage` is not a `geny.Writable`, so define a `ResponseWritable[HtmlPage]` once
(see [custom response bodies](/howtos/response-body.html)); then routes return pages directly:

<!-- example:start examples/scala-cli/html_hepek.sc -->
```scala
//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.26.0
//> using dep ba.sake::hepek-components:0.34.0

import java.io.OutputStream
import scalatags.Text.all.*
import ba.sake.hepek.html.HtmlPage
import ba.sake.sharaf.{html as _, *}
import ba.sake.sharaf.potateh.PotatehSharafServer

given ResponseWritable[HtmlPage] with
  def write(value: HtmlPage, outputStream: OutputStream): Unit =
    ResponseWritable[String].write("<!DOCTYPE html>" + value.contents, outputStream)
  def headers(value: HtmlPage): Seq[(HttpString, Seq[String])] =
    Seq(HttpString("Content-Type") -> Seq("text/html; charset=utf-8"))

val routes = Routes:
  case GET -> Path() =>
    Response.withBody(IndexView)
  case GET -> Path("hello", name) =>
    Response.withBody(HelloView(name))

PotatehSharafServer(routes, host = "localhost", port = 8181).start()

println(s"Server started at http://localhost:8181")

object IndexView extends HtmlPage:
  override def pageContent = div(
    p("Welcome!"),
    a(href := "/hello/Bob")("Hello world")
  )

class HelloView(name: String) extends HtmlPage:
  override def pageContent =
    div("Hello ", b(name), "!")
```
<!-- example:end -->
