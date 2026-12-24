---
layout: reference.html
title: Errors
description: Sharaf exception mapping reference
---

# {{ page.title }}

`ExceptionMapper` is a `PartialFunction[Throwable, Response[?]]`. Server constructors use `ExceptionMapper.default` unless another mapper is provided. `ExceptionMapper.json` returns JSON problem details.

| Condition | HTTP status |
| --- | --- |
| Query, JSON, or form parsing failure | 400 |
| `BadRequestException(msg)`, also for malformed URLs and bodies | 400 |
| `RejectedException(msg)` | 403 |
| `NotFoundException(resource)` | 404 |
| `MethodNotAllowedException(msg)` | 405 |
| `PayloadTooLargeException(msg)`, for a body over the [size limits](/reference/request.html#body-size-limits) | 413 |
| `UnsupportedMediaTypeException(msg)`, for a form with another content type | 415 |
| Validation failure | 422 |
| Other nonfatal exception | 500 |
| `UnsupportedMethodException(method)`, for an HTTP method Sharaf does not know | 501 |

The exceptions are in `ba.sake.sharaf.exceptions`, and you can throw them from your code. Their message is sent to the
client. For exceptions with status 500 only `Server error` is sent, and the exception is logged.

A request that matches no route is not an exception: the `notFoundHandler` answers it, with a plain text 404 by default.

The JSON mapper's problem details include `status`, `title`, `detail`, `type`, `instance`, and `invalidArguments`. Unhandled errors use a generic server error response.

See [error responses](/howtos/error-responses.html) and [custom exception handlers](/howtos/exception-handler.html).
