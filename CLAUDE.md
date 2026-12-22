# CLAUDE.md

This file provides guidance to Claude Code when working with this repository.

## Project Overview

Jasper: a self-hosted IMAP server for home experimentation. Uses Apache JAMES 3.9.1 *libraries*
(not the JAMES server distribution), wired by hand instead of with Guice, and runs inside
Jetty 12 (EE11) + Curacao 9.1.0.
Java 25 (to build and to run), single fat JAR, with a Vue 3 + Vite front end built into it.

## Build & Run Commands

```bash
mvn package                       # → dist/jasper-0.1-runnable.jar (runs tests, checkstyle, PMD, Vite build)
mvn test                          # end-to-end tests boot the full stack on ephemeral ports
mvn test -Dskip.installnodenpm -Dskip.npm   # backend only, no front end build
cd src/main/webapp && PATH="$PWD/node:$PATH" npm run dev   # Vite dev server (HMR) on :5173
tools/generate-self-signed-cert.sh # self-signed TLS keystore in certs/
java -cp dist/jasper-0.1-runnable.jar tools/HashPassword.java   # bcrypt hash for jasper.users
java -Dconfig.file=~/.config/jasper/jasper-dev.conf -jar dist/jasper-0.1-runnable.jar
```

With the dev server running, start Jasper with `-Djasper.vite.dev-server=http://localhost:5173` and
the pages load from it with hot module replacement.

## Architecture

- `Application` builds Jetty with curacao-jetty12-server's `CuracaoJettyServer.Builder`; Curacao
  then builds every `@Component` under the `jasper` boot-package.
  `JasperFreeMarkerConfig` reads the webapp base resource from the
  `CuracaoJettyServer.BASE_RESOURCE_CONTEXT_ATTRIBUTE` context attribute. The JAMES IMAP server is one of those components, so
  it starts/stops with the Servlet context (`CuracaoComponent.initialize()` / `destroy()`).
- `components/mailbox/InMemoryMailboxBackend` hand-wires the JAMES mailbox store (mappers,
  event bus, rights, quotas, search). `MailboxBackend` is the seam for a persistent backend.
- `components/imap/JamesImapServer` assembles Netty `IMAPServer` = decoder + processor chain
  + encoder, translating HOCON config into the Commons Configuration keys JAMES expects. It
  runs one `IMAPServer` per listener: plain text + STARTTLS, and implicit TLS (IMAPS) when TLS
  is enabled. `JasperImapConfig` validates TLS config at startup.
- JAMES's processor chain is wrapped by `OverridingImapProcessor`, which routes `LIST` to
  `SpecialUseListProcessor` so special-use attributes (from the config driven
  `SpecialUseMailboxTyper`) appear even in a plain LIST.
- `components/smtp/JamesSmtpServer` is mail submission (SMTP), one `SmtpSubmissionServer` per
  listener like IMAP: plain text + STARTTLS, and implicit TLS when TLS is enabled.
  `SmtpSubmissionServer` extends the same JAMES base class as `IMAPServer`
  (`AbstractConfigurableAsyncServer`) and runs the handler chain from the small `protocols-smtp`
  library, not JAMES's `SMTPServer`. `SubmissionAuthHook` requires `AUTH` as a Jasper user;
  `LocalDeliveryHook` hands the message to `MailDelivery` for recipients who are users
  (`smtp/LocalAddresses` maps addresses to users), to each registered `components/agent/Agent`
  it is addressed to (the agent's name at a local domain), and discards it for everyone else.
  Nothing is relayed. Agents are built in, not users: `components/agent/AgentRegistry` lists
  them (a new agent is one `Agent` implementation added to the list in its constructor), gives
  them to the hook, and reserves each name alone and at every local domain (a configured user
  with one fails startup; `UserAccountManager` refuses to create one). An agent runs on the SMTP
  thread, only after the message was accepted, and is given the user the client logged in as:
  an agent decides who sent a message from that, never from `From`, which the client writes and
  Jasper doesn't check. What it throws is logged. `JasperAgent` (`jasper@`) answers with a hello
  in the logged-in user's INBOX, composed by `MessageComposer`, and follows RFC 3834
  (`Auto-Submitted`) so it doesn't loop with an auto-responder that does too. TLS, hello name,
  connection limits and `require-ssl` come from `jasper.imap`, through
  `imap/JamesListenerConfiguration`.
- `components/users/InMemoryUserRepository` is the JAMES `Authenticator`/`Authorizator`
  (bcrypt users loaded from `jasper.users`, held in memory, mutable).
  `UserAccountManager` is the service layer on top: account changes plus their side effects
  (folder provisioning, quotas pushed into JAMES, disconnecting IMAP sessions, deleting mail).
- `controllers/api/v1` is the JSON HTTP API, in two parts.
  - Open, for integrations on localhost: `Status`, `Mailboxes` (list, append a raw message),
    `Messages` (`POST /api/v1/messages`, a JSON-described message), `Tls` (reload), and `Profiles`
    (`/users/{username}/mobileconfig`). `components/delivery/MessageComposer` builds the MIME
    message with mime4j (and stamps `X-Mailer: Jasper/<hash> (+<project URL>)`, from
    `JasperVersion.mailer()`, in the style of an HTTP `User-Agent`); `components/delivery/MailDelivery` appends it to
    each target's mailbox.
    Every delivery, by any path, goes through `MailDelivery.deliver`, which prepends an
    `X-Jasper-Delivered: by <hello-name> (Jasper <version>, build <hash>); <date>` trace header
    (it needs `ImapConfig` for the hello name). The version string is `JasperVersion.describe()`; SMTP's
    `Received:` header carries it too (`SmtpSubmissionServer.getSoftwareName`), but not the SMTP
    greeting, which anyone can read before logging in. `deliver` also converts bare LF and CR
    line endings to CRLF (`util/LineEndings`), since IMAP hands clients a message exactly as stored.
  - `/api/v1/admin/**`, for Remote Manager, behind an administrator's username and password
    (HTTP Basic, below): `Dashboard` (GET, one route per page, serving that page's record from
    `components/views` (`ServerView`, `UsersView`, `UserView`, `DiagnosticsView`,
    `ConfigurationView`), built by `components/views/Views` with sizes and times already formatted; `users` also lists the agents, and each user's `address`, the username or
    the username at `AgentRegistry.homeDomain`; `config` is `components/config/ConfigSummary`,
    every setting with where its value came from, and never a secret (the TLS password only as
    set, users only by name); `diagnostics` adds JVM internals and every metric
    in `metrics/JasperMetrics`, the registry JAMES records its command timers in), and `Accounts`
    (create, update, quota, disconnect, delete, all through `UserAccountManager`; and a
    test message, written by `JasperAgent.sendTestMessage` from `jasper@` the first local domain),
    and `Utilities` (`DELETE /api/v1/admin/messages`: every message of every user, through
    `UserAccountManager.clearAllMail`, which flags and expunges so quotas and clients follow).
  JSON request bodies are bound by a `@Mapper` per request type (`mappers/request/api`), which
  never hands a controller a null body. A username in an admin path arrives percent-encoded:
  `util/PathSegments.decode`. API responses are records implementing
  `entities/api/response/ApiResponse`, plain data with no status or headers. A route returns one
  as is for a 200 (`mappers/response/api/ApiResponseMapper`), or wraps it in Curacao's
  `ResponseEntity` for another success status, such as a 201
  (`ResponseEntity.status(SC_CREATED).body(...)`, rendered by `ResponseEntityMapper`), and then
  declares `ResponseEntity<T>` as its return type so the data can't be returned unwrapped; only
  errors are thrown. Everything a controller throws is rendered as a JSON error by
  `mappers/response/exceptions/ExceptionResponseMapper`, which overrides `render` to build the
  error body and sends it with `renderJson`. All three extend curacao-jackson's
  `AbstractJacksonReturnTypeMapper`, given the `ObjectMapper` from
  `components/JasperJacksonObjectMapper`. A mapper that throws leaves an empty 200, so none may
  throw while rendering.
- Remote Manager's page (`controllers/Index`) and the admin API are behind HTTP Basic
  authentication: their controllers extend `controllers/AbstractAdminController`, whose
  `@Controller(filters = AdminApiAuthenticationFilter.class)` (`filters/`) Curacao adds to every
  route below it, after `AllowedHostFilter` from `controllers/AbstractController`. The
  filter runs before Curacao maps the route's arguments (so no request body is read for someone
  not logged in) and either lets an administrator through or throws `ApiUnauthorizedException`, a
  JSON 401 carrying a `WWW-Authenticate` challenge in its headers (which is what makes a browser
  prompt); the filter never writes to the response.
  The page and the API share one realm, so a browser let in to the page sends the same login with
  the page's API requests. The filter leaves the administrator on the `CuracaoContext`
  (`ADMIN_PROPERTY`), and a route that needs them takes an `@Admin final User admin` argument
  (`annotations/Admin`), which `mappers/request/admin/AdminArgumentMapper` fills from there (and
  answers 401 for a route that doesn't list the filter). A `User` without `@Admin` is left null, so it is
  never given the administrator by mistake. `/static/*` (Jetty's servlet, not Curacao) is served to anyone. There are no
  sessions, cookies, login or logout routes. `components/admin/AdminAuthenticator` checks the
  header on every request: an enabled admin, with that password. A bcrypt check takes about
  200 ms, so it remembers a login that passed (a keyed digest of the username and password, next
  to the password hash they matched) and compares later requests with that, for as long as the
  user's hash is still that one. A new admin route must be in a controller that extends
  `AbstractAdminController`: nothing else guards it (`controllers/ControllersTest` fails for a
  route under `/admin/`, or one taking `@Admin`, in any other controller, and
  `AdminApiLoginEndToEndTest.everyRouteUnderAdminIsBehindTheLoginTest` asks each without a login).
- **Front end** ("Remote Manager"): `controllers/Index` renders `templates/index.ftl` (FreeMarker,
  through `JasperFreeMarkerContent.newHtmlBuilder`, the one use of curacao-freemarker left) for
  every GET outside `/api/` and `/static/`, to administrators only; the Vue app
  (`src/main/webapp`: `package.json`, `vite.config.js` and the sources in `vue/`, next to `static/` and `templates/`; Vite 8 + Vue 3 +
  vue-router, no other dependencies) mounts on `#app` and reads the context path, build and server
  name from its data attributes. Routes (`vue/main.js`): `/` (server), `/users`, `/new-user`,
  `/users/:username` (tabs by `?tab=`), `/utilities`, `/config`, `/diagnostics`, and a not-found catch-all. There is no login page and
  the app doesn't know who is logged in: the browser raises its own prompt when the index page
  is asked for, so the app only loads for an administrator. It sees a 401 from the API only if
  the login stops being valid while it is open and the new prompt is cancelled ("reload the page
  to log in"). The server and users pages load
  their record through `poll.js` every 10 s (paused while the tab is hidden, stopped by a 404 or
  401); the user page polls too, but its forms keep their own copy of what they edit, refilled
  only after a save. `vue/notice.js` is the one-line confirmation under the header. Links that
  leave the app (profiles, raw JSON) are plain `<a>`s built in `api.js`.
  `components/vite/ViteManifest` implements Vite's backend integration: it reads
  `static/app/manifest.json` for the hashed bundles, or, with `jasper.vite.dev-server` set, points
  the page at the Vite dev server. `vite.config.js`'s `base` and `outDir` must match
  `ViteManifest`'s `APP_DIR`. The frontend-maven-plugin installs Node into `src/main/webapp/node`
  (the system Node is never used) and runs `npm ci --ignore-scripts` and `npm run build`; its
  `npm ci` needs `package-lock.json` committed. Only `static/` and `templates/` go into the jar
  (`copy-resources` in the POM), never the sources, `node` or `node_modules`.
- `components/profile/MobileConfig` generates a user's Apple configuration profile as XML;
  `Profiles` serves it as a `MobileConfigEntity` on the open API, and `AdminProfiles` again under
  `/api/v1/admin` (the route Remote Manager links to, so a proxy needn't pass the open API). It
  names the server by `jasper.imap.hello-name`, and carries the server's certificate when
  `components/profile/ServerCertificate` finds a self-signed one in the configured chain.

## Gotchas

- FreeMarker is configured for HTML output with auto-escaping, and at compatibility level 2.3.34
  so Java record components work as properties (`${vite.styles}`). That record support lives
  in FreeMarker's `META-INF/versions/16` classes, so the shaded JAR's manifest must say
  `Multi-Release: true` (it does); without it a page using a record renders as an empty 200.
- The index page is minified by curacao-freemarker's `HtmlMinifier`, which *removes* line breaks
  and the whitespace around them, so keep each sentence on one template line. Never inline
  `<script>` in `index.ftl`: `HtmlCompressor` runs it through an ES3-era compressor that rejects
  modern syntax.
- Usernames are stored as JAMES spells them, lower case (`User`'s constructor), so one account
  has one spelling in config, sessions, URLs and comparisons. Parse a username from outside
  with `util/Usernames.parse`: `Username.of` throws for names such as `a@b@c`.
- App routes must not collide with username routes: the create page is `/new-user`,
  not `/users/new` (a user could be named "new").
- Every controller extends `controllers/AbstractController`, whose `@Controller` gives every
  route `AllowedHostFilter` (`filters/`), first, which refuses with a 403
  a request whose `Host` (without the port, lower case) isn't in `jasper.http.allowed-hosts`
  (`components/http/HttpConfig`): that is what stops DNS rebinding, a page pointing a name of its
  own at Jasper's localhost port. Curacao runs the filters of each `@Controller` up a route's
  class hierarchy, so a new controller must extend `AbstractController` (or
  `AbstractAdminController`); `controllers/ControllersTest` fails for one that doesn't. The JDK's HTTP client won't send a `Host` of a test's choosing, so
  `JasperEndToEndTest.requestToAnotherHostIsRefusedTest` writes its request on a socket.
- No CSRF tokens or security headers by design; a reverse proxy in front provides headers.
  Instead, every POST route checks its `Content-Type` with a route filter
  (`filters = JsonContentTypeFilter.class` or `Rfc822ContentTypeFilter.class` on its `@Route`,
  a 415 otherwise): a page on another site can only post forms and plain text without the
  browser asking first, and PUT and DELETE are always asked about. A browser sends an
  administrator's login with a request another site makes, so on the admin API this check is
  all that stops such a request. A new POST route needs the check; a new state-changing route should not be a GET. `POST /api/v1/tls/reload` is the one
  POST without it (no body, harmless to forge).
- curacao-jetty12-server needs a base resource: `src/main/webapp` from the source tree, or
  `webapp/` on the classpath in the fat JAR; don't delete `src/main/webapp`. Static files
  (`src/main/webapp/static`, including Vite's `static/app`) are served by Jetty 12's
  `ResourceServlet` at `/static/*` with `pathInfoOnly=false`; without that every file resolves
  one directory too high. Vite's file names carry a content hash, so a new build is fetched at
  once despite the one-hour cache header.
- JAMES 3.9.1 runs on Netty 4.1, which on Java 25 warns about `sun.misc.Unsafe` at startup
  unless the JVM is started with `--sun-misc-unsafe-memory-access=allow`. It works either way.
  Don't bump Netty to 4.2: JAMES is built against 4.1.
- An SMTP login is re-checked at every `MAIL FROM` (`SubmissionAuthHook`: the user still exists,
  is enabled, and has the password hash they logged in with), since there is no way to close a
  user's SMTP connections from outside as `JamesImapServer.disconnect` does for IMAP.
- The SMTP size limit is enforced by JAMES's `MailSizeEsmtpExtension`, which is registered
  before our hooks and answers 552; `LocalDeliveryHook` also declines a message JAMES marked
  failed, so a truncated one can never be delivered if that order changed.
- A route that isn't `void` must never return null: Curacao neither renders nor completes it, so
  the request hangs until the async timeout. Only a `void` route writes its own response.
- Curacao injects through the one constructor annotated `@Injectable`; a component without one
  needs a public no-argument constructor, or startup fails (as it does for two `@Injectable`s).
- Curacao picks the most specific of an app's `@Mapper`s for a type, and an app's mapper always
  beats Curacao's built-in ones. There is one `ExceptionResponseMapper` for `Exception`; it sends a
  `CuracaoException.WithStatus` (every `ApiException`) with that exception's own status and headers
  (`toResponseEntity()`).
- Curacao reads its configuration, and scans the boot package, once per JVM, so tests that boot
  the stack with their own config need a fresh JVM per test class (surefire `reuseForks=false`).
- Each JAMES listener needs a unique `jmxName` (it registers a JMX MBean under it).
- JAMES registers a server as a JMX MBean in `init()`, which only works for a class with a
  matching `<ClassName>MBean` interface (as `IMAPServer` has). `SmtpSubmissionServer` overrides
  `registerMBean()` / `unregisterMBean()` to skip registration instead.
- With `require-ssl`, JAMES's SMTP `AUTH` handler stops announcing AUTH before TLS but still
  accepts one sent anyway; `SubmissionAuthHook` is what refuses it. For `AUTH LOGIN`, and `AUTH
  PLAIN` without an initial response, JAMES prompts for and reads the password before the hook
  runs, so the refusal comes after a client that ignored the missing announcement has sent it.
- Records are built with `new X(...)`; a static factory exists only where it does work the
  constructor doesn't (`DeliveryResult.delivered`/`failed` take fewer arguments). The checks are
  made once, in the record's compact constructor (`checkNotNull` for each reference component
  that isn't `@Nullable`), so they run however it is built. A record never knows the type it is
  built from (a `User`, JAMES's `MailboxMetaData`), so the caller does the mapping, into a final
  local it then hands to a `ResponseEntity`. Checkstyle's eight-parameter limit doesn't apply to a
  record's canonical constructor, so a long record is built with `new` too; only `ServerView`
  (mostly strings) and `DeliverMessageRequest` (mostly null) have a nested `Builder`, used as
  `new ServerView.Builder().setX(...)...build()` (never a static `builder()` method), because a
  positional call to either is easy to get wrong. A forgotten setter for a primitive is 0 or false.
  The request bodies Jackson binds (`entities/api/request/v1`) have no checks of their own,
  because a failed check there would replace the controller's 400 with Jackson's; their
  controller, or `MessageComposer`, validates them.
- BouncyCastle (`bcprov`/`bcpkix`/`bcutil`) is pinned to one version in the pom; mixed
  versions break PEM key loading at runtime.
- `MailboxManager.list(session)` returns *all* mailboxes in the store; use
  `MailboxQuery.privateMailboxesBuilder(session)` for a user's own mailboxes.
- Find JAMES wiring examples in the JAMES repo's tests (e.g. `IMAPServerTest`,
  `InMemoryIntegrationResources`) at tag `james-project-3.9.1`.

## Code Style

Checkstyle and PMD run in `mvn package` with the rules from `kolich-build-config`, which
kolich-parent wires in; compiler warnings are errors. The style those rules enforce, and the parts
of it no rule can check, are written down in `CODESTYLE.md` at the root of kolich-parent: read it
before writing new code. Notably: `final` params/locals, member fields end in `_` and are assigned
in a constructor, every class is `final` or `abstract`, parameters start on a new line one per
line, public methods come before private ones, a method that can return null is `@Nullable`,
Javadoc is written in prose without `@param` or `@return` tags, streams collect into Guava's
immutable collections, test method names end in `Test`, and every `.java` file carries the
license header.

One rule Checkstyle doesn't catch: in a builder chain, every setter and the `.build()` go on their
own line, below the line that makes the builder, however short the chain is (library builders and
tests too). It is for readability, so two short forms stay on one line: a bare `rows.build()` on a
builder held in a local, and `ResponseEntity.status(SC_CREATED).body(created)`.
