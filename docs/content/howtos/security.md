---
layout: howto.html
title: Secure a production application
description: Configure Sharaf and pac4j authentication for a production deployment
---

# {{ page.title }}

This guide applies to Sharaf {{ site.data.project.artifact.version }} and its `sharaf-pac4j` integration. It assumes a
TLS-terminating reverse proxy and an application that is already reachable through its final public URL. Use the
[secure production defaults](/reference/secure-production-defaults.html) as the release checklist.

## Start deny-by-default

Put the application behind one `Pac4jSecurityHandler`. Register a `PathMatcher` that excludes only the endpoints that
must be public: typically the landing page, login page, callback, static assets, health endpoint, and logout endpoint.
Keep the callback and logout paths in both the matcher and `Pac4jSecurityConfig`; the handler processes those paths
before it delegates to application routes.

```scala
import scala.jdk.CollectionConverters.*
import org.pac4j.core.client.Clients
import org.pac4j.core.config.Config
import org.pac4j.core.matching.matcher.{DefaultMatchers, PathMatcher}
import ba.sake.sharaf.*
import ba.sake.sharaf.pac4j.*

val callbackPath = "/callback"
val clients = Clients(callbackPath, formClient) // use the client for your login mechanism
val pac4jConfig = Config(clients)

val publicRoutes = PathMatcher()
publicRoutes.excludePaths("/", "/login", callbackPath, "/logout", "/health")
publicRoutes.excludeBranch("/assets")
pac4jConfig.addMatcher("publicRoutes", publicRoutes)

val security = Pac4jSecurityConfig(
  pac4jConfig,
  clients = clients.getClients.asScala.map(_.getName()).mkString(","),
  matchers = s"${DefaultMatchers.SECURITYHEADERS},publicRoutes"
).withCallbackPath(callbackPath)
 .withLogoutPath("/logout")
 .withDefaultLogoutUrl("/")

val handler = Pac4jSecurityHandler(security, SharafHandler.exceptions(SharafHandler.routes(routes)))
```

Do not exclude a broad application branch merely to make a route work. Add an explicit public endpoint instead.
`DefaultMatchers.SECURITYHEADERS` enables pac4j's security-header matcher; add a Content Security Policy and the
HTTPS-specific headers at the proxy as described in the defaults page.

## Choose one authentication flow

### Form login

Use an indirect `FormClient` with a real user repository and a deliberately slow password hash such as bcrypt. The
[`user-pass-form` example]({{ site.data.project.gh.sourcesUrl }}/examples/user-pass-form) shows Sharaf's wiring.
Serve the login form and callback over HTTPS, rate-limit login attempts at the edge, and return the same failure message
for unknown users and bad passwords. Do not put credentials in query parameters or logs.

The callback executed by `Pac4jSecurityHandler` renews the session after successful authentication. Keep that behavior:
it changes the session identifier and protects against session fixation. Configure logout with `.withLogoutPath`; the
handler performs local logout and destroys the pac4j session. Logout changes state, so only `POST` logs out: use a form
(`<form action="/logout" method="post">`), not a link. Add `.withCentralLogout(true)` to also end the session at the
identity provider (OIDC RP-initiated logout).

### OAuth2 and OpenID Connect

Use pac4j's indirect OAuth/OIDC client, a callback URL that exactly matches the provider registration, and a fixed
public base URL. Load the client ID and secret from deployment secrets, not source code or a checked-in config file.
Validate issuer, audience, signature, expiry, and redirect URI through the provider-specific pac4j client settings.
Do not accept arbitrary `returnUrl` values after login; permit only local, allow-listed paths.

The [`oauth2` example]({{ site.data.project.gh.sourcesUrl }}/examples/oauth2) demonstrates the redirect flow. Treat it
as a development example: use the `sharaf-pac4j` handler for new applications rather than the older Undertow-specific
pac4j handler used there.

### JWT for an API

Use a direct `HeaderClient` and `NoOpSessionStore` for a stateless API. Supply a high-entropy signing key through a
secret manager, require a `Bearer` authorization scheme, set short expirations, and validate issuer/audience when your
token design has them. Rotate keys deliberately; never print generated tokens or signing keys at startup.

The [`jwt` example]({{ site.data.project.gh.sourcesUrl }}/examples/jwt) shows the handler shape. Its inline secret and
printed test token are intentionally not production configuration.

## Authorize separately from authentication

Use the [authorization How-to guides](/howtos/authorization.html) for runnable examples of authentication-only
routes, route-local role guards, application identity/context functions, ownership, ABAC, and scoped relationships.
Keep resource permission checks in service operations, and map application exceptions inside the pac4j boundary.
Authentication alone does not require looking up a domain user.

## Use a production session store

`InMemorySessionStore` is appropriate for local development and a single disposable process only. Sessions disappear on
restart and are not shared by replicas. For browser login, provide a `SessionStore` backed by Redis or a database and
pass it to `Pac4jSecurityConfig.withSessionStore`. `sharaf-jdbc-session` provides the JDBC option; it uses squery and
accepts any standard JDBC `DataSource` on the JVM or a Native-compatible JDBC driver such as SQLite on Scala Native.
Add the database driver and, on the JVM, a connection pool separately.

```scala
import ba.sake.sharaf.session.SessionConfig
import ba.sake.sharaf.session.jdbc.JdbcSessionStore

// Copy the database-specific template from sharaf-jdbc-session/resources into an
// application-owned, versioned Flyway/Liquibase migration and apply it first.
// The library never creates or migrates tables at runtime.

val sessions = JdbcSessionStore(dataSource, SessionConfig.default)

val security = Pac4jSecurityConfig(pac4jConfig, clients = "FormClient")
  .withSessionStore(sessions)
  .withCallbackPath("/callback")
  .withLogoutPath("/logout")
```

Copy one of `schema-h2.sql`, `schema-mysql.sql`, `schema-postgresql.sql`, or `schema-sqlite.sql` from
`sharaf-jdbc-session/resources/ba/sake/sharaf/session/jdbc/` into your application's migration directory and assign its
own version. Published artifacts expose the same files on the classpath under
`/ba/sake/sharaf/session/jdbc/schema-<database>.sql`; this is useful for tests or build tooling, but do not execute them
at application startup. They are templates, not automatically-discovered Flyway migrations, so this library cannot
interfere with an existing migration history. The store serializes each session value as JSON and atomically replaces the
old ID when a session is regenerated. It enforces idle and absolute expiry on load; call `sessions.deleteExpired()`
periodically to remove abandoned expired rows. Database and serialization failures are propagated, so monitor failed
reads/writes. Encrypt access to the backing service, restrict it to the application network, and test it with two
application instances: log in through one, use the cookie through the other, regenerate on login, then verify that logout
and expiry invalidate both IDs.

The handler emits a `SHARAF_SESSION` cookie with `Secure`, `HttpOnly`, `SameSite=Strict`, path `/`, and a 30-minute
maximum age. `Secure` means browser login requires HTTPS. If cross-site login is a requirement, design the cookie and
CSRF protections together rather than weakening `SameSite` by default.

## Protect browser forms

Wrap your routes with `SharafHandler.csrf`, inside `SharafHandler.sessions`. It rejects POST, PUT, PATCH and DELETE
requests that do not carry the session's CSRF token with `403 Forbidden`:

```scala
val handler = SharafHandler.sessions(
  SharafHandler.exceptions(
    SharafHandler.csrf(SharafHandler.routes(routes), exempt = _.params.path.segments.headOption.contains("api"))
  )
)
```

Put the token in every form as a hidden `_csrf` field, and send it from htmx in the `X-CSRF-Token` header:

```scala
html"""
  <body hx-headers:inherited='{"X-CSRF-Token": "${Csrf.token}"}'>
    <form method="POST" action="/customers">
      <input type="hidden" name="_csrf" value="${Csrf.token}">
      ...
    </form>
  </body>
"""
```

htmx 4 passes an attribute on to child elements only with `:inherited`; in htmx 2, write plain `hx-headers`.

The token is compared in constant time and belongs to one session ID: regenerating the session after login issues a new
one. A token lasts as long as its session, so the session's idle and absolute timeouts also bound the token; it is
not rotated on every request, which keeps the Back button, several tabs and htmx working. Do not rely on `SameSite` alone. Use `exempt` for a bearer-token API, whose credentials the browser does not send
automatically.

Wrap the application with `SharafHandler.securityHeaders` for a restrictive Content Security Policy, HSTS,
`Referrer-Policy` and related headers, and avoid inline scripts where practical. Tune the policy for your
application and add a `Permissions-Policy`; see [security headers](/howtos/security-headers.html).

## Deploy behind a trusted proxy

Terminate TLS at a proxy you operate and permit traffic to the Sharaf process only from that proxy. Strip client-supplied
`Forwarded`, `X-Forwarded-For`, `X-Forwarded-Host`, and `X-Forwarded-Proto` headers, then set trusted replacements at
the proxy. Do not use forwarded headers received directly from the internet for redirect URLs, callback URLs, audit
identity, or access-control decisions.

Configure the external HTTPS URL explicitly in your OAuth/OIDC provider and pac4j client. Test login, callback, and
logout through that URL—not only against `localhost`—before release.

## Keep secrets and requests bounded

Read signing keys, OAuth client secrets, database credentials, and encryption keys from the deployment environment or a
secret manager. Validate that required values are present and sufficiently strong during startup, redact them from
configuration dumps and errors, and rotate them with a documented procedure.

Sharaf rejects bodies over its [body size limits](/reference/request.html#body-size-limits) with
`413 Payload Too Large` before reading them in full; lower them to what your application needs. Also bound body size,
timeouts and request rates at the reverse proxy.

## Test the real security boundary

Use a stateful HTTP client in integration tests and run the server through the same handler composition as production.
At minimum, cover:

- unauthenticated access is rejected or redirected;
- valid and invalid form/OIDC/JWT credentials have the expected outcome;
- a user without the required role receives `403`;
- login regenerates the session and logout invalidates it;
- state-changing browser requests without a CSRF token fail;
- the session cookie and security headers are present on both success and denial responses;
- an oversized request is rejected; and
- the public HTTPS URL, proxy redirects, and OAuth callback work end-to-end.

The `sharaf-pac4j` test suite exercises form, JWT, roles, OIDC, logout, session fixation and cookie flags, and baseline
security headers.
Keep application-specific authorization and CSRF tests alongside the application: they are part of its public security
contract.
