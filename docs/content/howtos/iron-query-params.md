---
layout: howto.html
title: Iron Query Parameters
description: Sharaf How To Iron Query Parameters
---

# {{ page.title }}

Add Iron to your project and derive a `QueryStringRW` for refined types from the underlying type's instance with
Querson's `emap`:

```scala
import ba.sake.querson.*
import ba.sake.sharaf.*
import io.github.iltotore.iron.*
import io.github.iltotore.iron.constraint.all.*

given [A, C](using rw: QueryStringRW[A], constraint: RuntimeConstraint[A, C]): QueryStringRW[A :| C] =
  rw.emap(_.refineEither[C])(identity)

type SearchTerm = String :| Not[Blank]
case class SearchQuery(term: SearchTerm) derives QueryStringRW
```

Read it with the normal request API:

```scala
val query = Request.current.queryParams[SearchQuery]
```

A value that fails its constraint is reported like any other invalid query parameter. With `ExceptionMapper.json`
it is a `400 Bad Request` problem details response, with the field and Iron's message in `invalidArguments`.

See the [full example]({{site.data.project.gh.sourcesUrl}}/examples/scala-cli/iron_query_params.sc).
