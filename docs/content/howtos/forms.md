---
layout: howto.html
title: Forms
description: Sharaf How To Forms
---

# {{ page.title }}

Sharaf parses form data with [Formson](https://github.com/sake92/formson).
Its README covers all supported types, error messages and writing options.

These annotations work in any class read with `Request.current.bodyForm[T]`, `bodyFormValidated[T]` or
`bodyFormState[T]`. See the [forms tutorial](/tutorials/forms.html) for the basics, and
[upload a file](/howtos/upload-file.html) for files.

## How to bind a comma-separated form field?

Annotate the sequence with `@delimited` to read it from one input, split on a separator:
```scala
import ba.sake.formson.*

case class PostForm(title: String, @delimited(",") tags: Seq[String]) derives FormDataRW
```
```html
<input name="title" value="Hello">
<input name="tags" value="scala,web">
```
The result is `PostForm("Hello", Seq("scala", "web"))`.

It works for `Seq`, `List`, `Vector` and `Set` fields. Empty items are skipped, and fields without the annotation are
not split. See [delimited sequences](https://github.com/sake92/formson#delimited-sequences).

## How to share form fields without a prefix?

The inputs of a nested case class are named with a prefix, like `address[street]`. Annotate the field with `@flatten`
to read them as if they were declared in the enclosing class:
```scala
import ba.sake.formson.*

case class Address(street: String, city: String = "Sarajevo") derives FormDataRW
case class CustomerForm(name: String, @flatten address: Address) derives FormDataRW
```
```html
<input name="name" value="Amira">
<input name="street" value="Main">
```
The result is `CustomerForm("Amira", Address("Main", "Sarajevo"))`.

See [flattening](https://github.com/sake92/formson#flattening).

## How to keep unknown form fields?

Form fields that no class field reads are ignored. Collect them with an `@other` field:
```scala
import ba.sake.formson.*

case class CommentForm(text: String, @other rest: Map[String, Seq[FormValue]]) derives FormDataRW
```
```html
<input name="text" value="Hi">
<input name="source" value="mail">
```
The result is `CommentForm("Hi", Map("source" -> Seq(FormValue.Str("mail"))))`.

See [other fields](https://github.com/sake92/formson#other-fields).

## How to bind an enum whose cases have fields?

The case name is read from the `@type` key. Rename the key with `@discriminator`:
```scala
import ba.sake.formson.*

@discriminator("kind")
enum Payment derives FormDataRW:
  case Card(number: String)
  case Transfer(iban: String)

case class OrderForm(item: String, payment: Payment) derives FormDataRW
```
```html
<input name="item" value="book">
<select name="payment[kind]">
  <option>Card</option>
  <option selected>Transfer</option>
</select>
<input name="payment[iban]" value="BA39">
```
The result is `OrderForm("book", Payment.Transfer("BA39"))`. Only the inputs of the selected case are read.

See [sum types](https://github.com/sake92/formson#sum-types).

## How to bind a custom form field?

Map an existing instance. `emap` can reject a value with a message:
```scala
import ba.sake.formson.*

case class Email(value: String)
object Email:
  given FormDataRW[Email] = FormDataRW[String].emap { s =>
    Either.cond(s.contains('@'), Email(s), "must contain @")
  }(_.value)
```

Use `bimap` when no check is needed, or when the conversion throws for an invalid value:
```scala
given FormDataRW[java.util.Currency] =
  FormDataRW[String].bimap(java.util.Currency.getInstance)(_.getCurrencyCode)
```

Then you can use it:
```scala
case class ContactForm(email: Email) derives FormDataRW
```
The value `abc` is answered with `400 Bad Request`, and the error `email: must contain @, got "abc"`.
With `bodyFormState` the message is in `errorsOf("email")` instead.

See [custom types](https://github.com/sake92/formson#custom-types).
