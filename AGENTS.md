# AGENTS.md

## Build System

This project uses **deder**, not sbt or mill. Config lives in `deder.pkl` (Pkl-based DSL).

```sh
# Install (once)
brew install sake92/tap/deder

# Common commands
deder exec -t compile                      # compile all modules
deder exec -t test                         # run all tests
deder exec -t test -m sharaf-undertow-test # test single module (use the *-test module)
deder exec -t test -m sharaf-core-jvm-test-3.9.0 -- ba.sake.sharaf.routing.PathTest  # single test class
# cross-built modules carry platform + Scala version: sharaf-core-{jvm,native}-test-3.9.0
deder exec -t runMvnApp fmt                # format all sources with scalafmt
deder exec -t publishLocal                 # publish jars to local ~/.ivy2
deder exec -t mimaReportBinaryIssues       # binary compatibility against the last release
```

## Architecture

- **Scala 3 only** — no Scala 2 support; use the version in `deder.pkl` (currently 3.9.0)
- **Multi-module monorepo** with ~8 library modules + ~10 example modules (see `deder.pkl`)
- **sharaf-core** is the central module. Server modules (undertow, http4s, potateh, snunit) adapt it to specific HTTP servers. Companion libraries validson, querson and formson provide validation/parsing; they live in their own repos (sibling checkouts `../validson`, `../querson`, `../formson`) and sharaf-core depends on their published artifacts (versions in `deder.pkl`). To test a local change, `deder exec -t publishLocal` there and bump the version here.
- **Cross-platform**: JVM except snunit; Scala Native for core, http4s, potateh, snunit, jdbc-session. Check enabled modules and platform versions in `deder.pkl`; keep JVM APIs out of shared/Native sources.
- **Source layout** differs from standard sbt: `src/` (shared code), `src-jvm/` (JVM-only), `src-native/` (Native-only). Server modules follow this pattern too

## Testing

- Framework: **munit** (`munit.FunSuite`) — not ScalaTest
- Assertions use `assertEquals`, `assertNotEquals`, `test("name") { ... }`
- Integration tests use **sttp client4** (`sttp.client4.quick.*`) against locally-started servers
- Start the application's real Sharaf server/handler composition (e.g. `UndertowSharafServer`); bind to port `0` and read the server's bound port and stop the server after testing. Reuse `sharaf-pac4j/test/` security helpers for auth tests.
- **Abstract test base classes** live in `sharaf-core/test/`. Each server module's tests extend these classes, providing a concrete server. Example: `AbstractSharafHandlerTest` in core → `SharafHandlerTest` in undertow/potateh

## Code Conventions

- In hot paths, avoid `boundary.break` across `try` blocks or nested functions: it can throw and unwind on Scala Native. Never let a broad catch intercept a `break`.

- Prefer named tuples with descriptive field access over positional tuples wherever practical; keep ordinary key-value pairs for maps.
- **Scalafmt 3.7.15**, Scala 3 dialect, max 120 chars per line. Format with `deder exec -t runMvnApp fmt`
- **Immutable builder pattern** for `Response`, `CorsSettings`, `Cookie` — use `.withStatus()`, `.settingHeader()`, `.settingCookie()` etc.
- **Evolvable public types**: no public case-class constructors in library APIs, since adding a field breaks `apply`/`copy`/`unapply`. Use a private constructor (`final case class X private (...)` when equality or JSON derivation is needed, else `final class X private`), a companion factory for the required fields, and `with*` methods; exceptions are plain classes. Give new methods on traits that users or adapters implement (`SessionStore`, `Session`, `ContentEncoder`, `Request`, `Format`, `ResponseWritable`, `FromPathParam`, `SharafHandler`) a default body, or every outside implementation breaks; MiMa reports a new abstract member as `ReversedMissingMethodProblem`, so never filter that for these traits.
- **Context functions** for `Request` access: route handlers get `given Request`, use `Request.current` anywhere
- **Typeclass-based serialization**: use `derives JsonRW`, `derives QueryStringRW`, `derives FormDataRW` on case classes. Validation uses `derives Validator` from validson
- **JSON endpoints** use `JsonRW` from `ba.sake.tupson` and `Response.withBody(value)`. Configure `ExceptionMapper.json` for JSON errors. Derivation (Tupson, Querson, Formson) reads case class defaults from the generated `<init>$default$N` methods, so `-Yretain-trees` is not needed; don't reintroduce tree-based default lookups.
- **Existing core dependencies**: reuse Tupson for JSON, sttp model (`StatusCode`, `HeaderNames`, `QueryParams`; core does not depend on sttp client) for HTTP types, Formson for forms, Querson for queries, and Validson for validation. For outbound HTTP and tests add sttp client4 to the module (test modules already list it). Avoid parallel JSON libraries or `java.net.http.HttpClient` unless a concrete requirement calls for them; select a platform-compatible sttp backend.
- **Request validation** belongs at the route boundary. Define input constraints with `ba.sake.validson.Validator[T]` and use `Request.current.bodyJsonValidated[T]`, `bodyFormValidated[T]`, or `queryParamsValidated[T]`. Plain `bodyJson[T]`, `bodyForm[T]`, and `queryParams[T]` only parse. See `docs/content/tutorials/validation.md`.
- **Business rule failures** such as duplicate records or invalid state transitions should be explicit domain results (for example, `Either[DomainError, T]`). Map them to HTTP responses in the route. Reserve exceptions in business logic for unexpected failures.
- **Response compression**: `SharafHandler.gzip` or `SharafHandler.compression` with `ContentEncoder`s; JVM brotli lives in `sharaf-brotli` (brotli4j). See `docs/content/howtos/response-compression.md`.
- **Multipart forms** have adapter-specific support. See `docs/content/reference/servers.md`.
- **Server adapters**: Undertow is stable; http4s is beta; Potateh and snunit are experimental. Check platform and multipart support in `docs/content/reference/servers.md`.
- **Authentication (JVM)**: use `sharaf-pac4j` (`Pac4jSecurityConfig`, `Pac4jSecurityHandler`, `SecurityService`); add pac4j HTTP/JWT/OAuth/OIDC modules as needed. Follow `examples/user-pass-form/`, `examples/jwt/`, `examples/oauth2/`, and `sharaf-pac4j/test/`. Production browser auth needs HTTPS, CSRF protection, shared persistent sessions for replicas, and external secrets; stateless bearer APIs can use `NoOpSessionStore`.
- **JDBC sessions (JVM/Native)**: `sharaf-jdbc-session` supplies Squery-backed `JdbcSessionStore`; add a driver and any JVM pool, apply application-owned migrations from its schema templates, and schedule `deleteExpired()`. See `docs/content/howtos/security.md`.
- **HTML/UI**: core (JVM and Native) has `html""`/`xml""` interpolators from `ba.sake.sharaf.html` (adapted from Twirl's api, exported from `ba.sake.sharaf`); add other formats by implementing `Format[T]` and `BufferedContent`; optional `sharaf-hepek-components` adds Hepek `HtmlPage` responses via `ba.sake.sharaf.hepek.given`. Scalatags is separate. Reuse `examples/htmx/` for HTML fragments and the existing htmx version; see `examples/scala-cli/html*.sc` for rendering alternatives.
- **Config/logging**: Undertow includes Tupson Config/Typesafe Config (`docs/content/howtos/external-config.md`). Log with Scribe (`scribe.info`, a core dependency on JVM and Native), not SLF4J/println; `SharafHandler.accessLog` adds request IDs via Scribe MDC (`docs/content/howtos/logging.md`). Some examples still add Logback for SLF4J-based libraries.
- **SQL/OpenAPI**: follow `docs/content/tutorials/sql.md` for Squery (optional outside JDBC sessions), and `docs/content/tutorials/openapi.md` for build-time OpenAPI4s with Sharaf/Tupson/Validson and optional sttp clients. Keep the application's build tool and generator off its runtime classpath.
- **Squery code generation**: prefer generated row models and DAOs where they fit over equivalent hand-written mappings/CRUD; generate against the migrated schema through the existing build integration or Squery CLI. See https://sake92.github.io/squery/tutorials/codegen.html.
- **Migrations**: when requested without a specified tool, default to Flyway; honor an explicit choice or established migration setup. Use application-owned, versioned migrations (including JDBC session tables), then regenerate Squery models/DAOs after schema changes.
- **Supporting dependencies**: `geny.Writable` response bodies are supported, including their content type. Fastparse, sourcecode, and scala-java-time serve parsing/derivation/platform needs; prefer Sharaf's public parsing APIs. jBCrypt is a form-login example dependency; pac4j-testkit/mock-oauth2-server, H2/Native SQLite, and jQuery are test/example dependencies. Consult `deder.pkl` for versions/scopes before adding libraries.
- **Route definitions** use pattern matching on `(HttpMethod, Path)` tuples: `case GET -> Path("hello", name) =>`

## Module → Package Map

| Directory | Scala package |
|---|---|
| `sharaf-core` | `ba.sake.sharaf` |
| `sharaf-undertow` | `ba.sake.sharaf.undertow` |
| `sharaf-http4s` | `ba.sake.sharaf.http4s` |
| `sharaf-snunit` | `ba.sake.sharaf.snunit` |
| `sharaf-hepek-components` | `ba.sake.sharaf.hepek` |
| `sharaf-pac4j` | `ba.sake.sharaf.pac4j` |
| `sharaf-brotli` | `ba.sake.sharaf.brotli` |
| `sharaf-jdbc-session` | `ba.sake.sharaf.session.jdbc` |

## Development Workflow

- **Worktrees**: Create isolated git worktrees in `.worktrees/` (already gitignored)
- Shut down any Deder server you start in a worktree with `deder shutdown` from that worktree when finished.
- **Benchmarks**: shared SMH sources in `benchmarks/src`, run with `deder exec -m benchmarks-jvm -t microbenchRun -- ...` (or `benchmarks-native`); every source must compile on both platforms. Compare against a base commit with `scala-cli scripts/bench.scala -- compare main [--platform jvm|native]`. See `benchmarks/README.md`.
- **SPL/plan files**: Never commit specs/plans
- PRs target `main`, merge when CI passes

## Release

- Scala CLI examples use published Sharaf releases; use only APIs available in their declared dependency version, and update them for new APIs after release.
- Tag-based release: `./scripts/release.sh <version>` — commits, tags, and pushes
- After a release, bump `sharafPrevious` in `deder.pkl`: it is the MiMa baseline. `deder exec -t mimaReportBinaryIssues` checks published modules against it (CI reports problems as warnings). For an intended break, add a `MiMa.ProblemFilter` under `backwardIssueFilters` keyed by the baseline version.
- On tag push, CI runs tests then publishes non-example modules to Sonatype; `sharaf-http4s` and `sharaf-snunit` publish only snapshots

## Docs

- Static site built with FlatMark, stored in `docs/`, served via GitHub Pages
- Sync example snippets between HTML comment markers in `docs/content/` with `scala docs/sync_examples.scala -- --write`; CI checks them with `scala docs/sync_examples.scala`
