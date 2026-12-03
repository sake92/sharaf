---
layout: reference.html
title: Dependencies
description: Sharaf artifact coordinates and build settings
---

# {{ page.title }}

The coordinates below use Scala 3.9.0 and Sharaf {{site.data.project.artifact.version}}. Artifact group: `{{site.data.project.artifact.org}}`.

| Build tool | Potateh dependency |
| --- | --- |
| Scala CLI | `//> using dep {{site.data.project.artifact.org}}::{{site.data.project.artifact.name}}:{{site.data.project.artifact.version}}` |
| sbt | `"{{site.data.project.artifact.org}}" %% "{{site.data.project.artifact.name}}" % "{{site.data.project.artifact.version}}"` |
| Mill | `ivy"{{site.data.project.artifact.org}}::{{site.data.project.artifact.name}}:{{site.data.project.artifact.version}}"` |

Derivation of `JsonRW`, `QueryStringRW` and `FormDataRW` handles case class default values without extra scalac flags. Sharaf releases up to 0.24.x needed `-Yretain-trees` for Querson and Formson defaults.

`sharaf-core` depends on [Scribe](https://github.com/outr/scribe) for logging; see [logging and request IDs](/howtos/logging.html).

The [servers and platforms reference](/reference/servers.html) lists other Sharaf artifacts.
