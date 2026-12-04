---
layout: howto.html
title: Redirect
description: Sharaf How To Redirect
---

# {{ page.title }}


Use the `Response.redirect` function:
```scala
case POST -> Path("signup") =>
    // ... save the form
    Response.redirect("/welcome")
```

This redirects the request to "/welcome" with status `303 See Other`, so the browser follows it with a GET.
Use it after a form submission and for other temporary redirects.

For a URL that moved for good, use `Response.redirectPermanent`, which sends `301 Moved Permanently`:
```scala
case GET -> Path("a-deprecated-route") =>
    Response.redirectPermanent("/this-other-place")
```

Browsers may cache a `301` indefinitely, so do not use it for redirects that can change.
For any other status, set it explicitly: `Response.redirect("/elsewhere").withStatus(StatusCode.TemporaryRedirect)`.
