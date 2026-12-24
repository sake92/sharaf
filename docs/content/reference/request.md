---
layout: reference.html
title: Request
description: Sharaf request API reference
---

# {{ page.title }}

Route handlers have a contextual `Request`; `Request.current` retrieves it.

| Member | Result or requirement |
| --- | --- |
| `headers` | `Map[HttpString, Seq[String]]` |
| `cookies` | `Seq[Cookie]` |
| `rawPath` | Path as the client sent it: percent-encoded, with any trailing `/`, without the query |
| `queryStringRaw` | Query string as the client sent it, without `?`; `None` when there is none |
| `queryParamsRaw` | Raw query parameter map |
| `queryParams[T]` | Parsed value; requires `QueryStringRW[T]` |
| `queryParamsValidated[T]` | Parsed and validated value; also requires `Validator[T]` |
| `bodyInputStream` | Request body as a stream; can be read once, instead of the other body members |
| `bodyString` | Request body as a string |
| `bodyJsonRaw` | JSON syntax tree (`ba.sake.tupson.Json`) |
| `bodyJson[T]` | Parsed JSON; requires `JsonRW[T]` |
| `bodyJsonValidated[T]` | Parsed and validated JSON; also requires `Validator[T]` |
| `bodyJsonLines[T]` | Lazy `Iterator[T]` over newline-delimited JSON; can be read once; requires `JsonRW[T]` (added after 0.26.0) |
| `bodyFormRaw` | Raw form data map |
| `bodyForm[T]` | Parsed form data; requires `FormDataRW[T]` |
| `bodyFormValidated[T]` | Parsed and validated form data; also requires `Validator[T]` |
| `bodyFormState[T]` | A `FormState[T]` with the submitted values and per-field errors, for showing an HTML form again; does not throw for invalid input |

The [read the request how-to](/howtos/read-request.html) has examples for headers, cookies and raw bodies.

The raw maps contain decoded names and values before typed conversion. URL-encoded
parsing and error behavior are listed in [Request parsing](/reference/parsing.html#query-strings-and-url-encoded-forms).

Query and form target types are products such as case classes or named tuples. Parsing and validation failures are mapped by the server's `ExceptionMapper`.

| Target type | Example |
| --- | --- |
| Case class | `case class Search(q: String) derives QueryStringRW` |
| Named tuple | `(q: String, perPage: Int)` |
| Union of named tuples | `(firstName: String) \| (lastName: String)` |
| Named tuple with a union field | `(id: Int \| String)` |

Named tuples do not currently support the validation methods. For validated input, use a case class with a `Validator` instance.

## Body size limits

The body readers stop at a size limit and answer `413 Payload Too Large`, before reading the rest of the body:

| Limit | Applies to | Default |
| --- | --- | --- |
| `maxBodyBytes` | `bodyString`, `bodyJson`, `bodyJsonRaw`, `bodyJsonValidated` | 8 MB |
| `maxFormBytes` | URL-encoded forms | 1 MB |
| `maxMultipartBytes` | whole multipart forms | 32 MB |
| `maxFileBytes` | each uploaded file | 16 MB |

A query string or URL-encoded form with more than `maxQueryParams` or `maxFormParams` params (1000 each, repeated names included) is rejected with `400 Bad Request`.

`bodyInputStream` and `bodyJsonLines` are not limited. Change the limits on the server; the server's own limit is raised to match:

```scala
val limits = BodyLimits.default.withMaxFileBytes(100L * 1024 * 1024).withMaxMultipartBytes(110L * 1024 * 1024)
UndertowSharafServer(routes, bodyLimits = limits)    // or PotatehSharafServer(routes, bodyLimits = limits)
```
