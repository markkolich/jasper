# 📬 Jasper Mail

A self-hosted IMAP and SMTP mail server for a home network, written in Java on the
[Apache JAMES](https://james.apache.org/) protocol and mailbox libraries.

Mail clients (Apple Mail on iOS and macOS, Thunderbird, mutt, ...) connect to it like any other
mail server, and scripts and devices on the network drop mail into it over SMTP or a JSON API. It
never sends mail out: mail for anyone who isn't one of its users is quietly discarded. **Mail is
kept in memory, so a restart empties every mailbox.**

<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/server-dark.png">
    <img src="docs/server-light.png" alt="Remote Manager's server page: listeners, TLS, open connections, accounts and the Java runtime" width="100%">
  </picture>
</p>

<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/users-dark.png">
    <img src="docs/users-light.png" alt="The users page: each account's status, messages, storage, quota, open sessions and last login, with a button to send it a test message" width="100%">
  </picture>
</p>

## Features

- **Works with the mail apps you have.** IMAP4rev1 with IDLE, MOVE, quotas and special-use folders,
  so Apple Mail, Thunderbird and the rest find Sent, Drafts, Junk, Trash and Archive on their own.
- **Set up an iPhone in one tap.** Each user's Apple configuration profile (`.mobileconfig`), servers, ports and
  username filled in, plus the server's certificate when it is self-signed. AirDrop it, install
  it, type the password.
- **Encrypted, and simple about it.** STARTTLS and implicit TLS (993, 465) from a PKCS12
  keystore or PEM files; a script makes a certificate signed by a one-off authority whose key is
  thrown away. Certificates reload without a restart.
- **Sends mail without being an open relay.** SMTP submission for logged-in users only. Mail for
  Jasper's users lands in their INBOX; mail for anyone else is accepted and discarded, so nothing
  ever leaves the house.
- **Built for scripts and devices.** A JSON API composes and delivers a message, with HTML and
  attachments, to any user and folder; a raw RFC 822 message can be appended as is. Cron jobs,
  Home Assistant and printers can use SMTP instead.
- **A mail agent of its own.** `jasper@` answers whatever is sent to it (for now, with a hello).
  More agents plug in behind one Java interface.
- **Remote Manager.** A web console, behind HTTP Basic authentication for
  administrators: create, disable and delete users, set quotas, disconnect sessions, send a test
  message, download a mail profile, and see diagnostics, from the JVM's memory and threads to a
  timer for every IMAP and SMTP command.
- **One runnable JAR.** Java 25, Jetty 12 and [Curacao](https://github.com/markkolich/curacao), with
  the Vue front end built into it; users come from one HOCON config file.

## Build

Requires Java 25 and Maven.

```bash
mvn clean package   # → dist/jasper-0.1-runnable.jar
```

The build also builds Remote Manager's front end (Vue, bundled by Vite) from `src/main/webapp`
into the JAR. It installs its own Node and npm under `src/main/webapp/node`; the system's are
never used. To build only the Java side, add `-Dskip.installnodenpm -Dskip.npm`.

## Run

1. Hash a password for each user:

   ```bash
   java -cp dist/jasper-0.1-runnable.jar tools/HashPassword.java
   ```

2. Create `~/.config/jasper/jasper-dev.conf` (kept out of the repo on purpose):

   ```hocon
   include "application"

   jasper.users = [
     { username = "mark", password = "$2a$12$...hash from step 1...", full-name = "Mark", admin = true }
   ]
   ```

3. Start it:

   ```bash
   java -Dconfig.file=$HOME/.config/jasper/jasper-dev.conf -jar dist/jasper-0.1-runnable.jar
   ```

   On Java 25, Netty (which JAMES runs on) prints `sun.misc.Unsafe` deprecation warnings at
   startup. They're harmless; add `--sun-misc-unsafe-memory-access=allow` after `java` to
   silence them.

   IMAP listens on `127.0.0.1:1143` and SMTP on `127.0.0.1:1587`; the admin UI is at
   http://127.0.0.1:8080/jasper/ and the HTTP API under `127.0.0.1:8080/jasper/api/v1`.

   In IntelliJ, use the shared **jasper-dev** run configuration (in `.run/`) instead. It runs
   `jasper.Application` with `~/.config/jasper/jasper-dev.conf` from the project root, serving the front end
   last built into `src/main/webapp/static/app`.

To work on the front end, run the Vite dev server and point Jasper at it; pages then load from
it with hot module replacement:

```bash
cd src/main/webapp && PATH="$PWD/node:$PATH" npm run dev     # Vite, on http://localhost:5173
java -Djasper.vite.dev-server=http://localhost:5173 -Dconfig.file=$HOME/.config/jasper/jasper-dev.conf \
  -jar dist/jasper-0.1-runnable.jar
```

## Remote Manager (admin UI)

A web console at `/jasper/`: a single-page Vue app, light or dark with the system. It has no
login page of its own: before any of it loads, your browser asks for a username and password
(HTTP Basic authentication), and takes those of any user with `admin = true`. From there you
can:

- see server information: listeners, TLS, connections, uptime, memory
- see the configuration: every setting Jasper started with, and whether it came from Jasper's
  defaults or your config file (never a secret: the TLS password shows only as set)
- see diagnostics: the server's internals, totals across all mailboxes, the JVM (memory,
  threads, garbage collection) and every metric JAMES records, such as a timer per IMAP
  command
- list users, with status, storage used, quota, open sessions, and last login, and Jasper's
  mail agents alongside them
- create users (their default folders are set up immediately)
- edit a user: full name, enabled/disabled, administrator rights, storage and message
  quotas (enforced on every IMAP APPEND), their folders, and their open IMAP sessions
  (with a "Disconnect all" button)
- delete a user and all of their mail
- delete all mail on the server, every message of every user, from the Utilities page (the
  folders stay)
- send a user a test message from Jasper's own agent (`jasper@` your first local domain): it lands
  unread in their INBOX, and replying to it gets the agent's answer
- download a user's settings as an Apple configuration profile (see
  [Connect a mail client](#connect-a-mail-client))

Users are loaded from `jasper.users` at startup and held in memory, like the mailboxes:
changes made in Remote Manager last until the server restarts. Disabling a user disconnects their
open IMAP sessions, and ends their SMTP connections at their next message. You can't disable,
demote, or delete your own account. Passwords can't be changed in Remote Manager: change the hash
in `jasper.users` and restart.

The app is drawn from, and makes its changes through, a JSON API under `/jasper/api/v1/admin`,
which needs an administrator's username and password with every request. The same routes work
from a script (every route, with examples, is under [API](#api)):

```bash
curl -u mark http://127.0.0.1:8080/jasper/api/v1/admin/users
```

There are no sessions and no cookies, so there is nothing to log out of: a browser keeps
sending the username and password until it is closed. An administrator is locked out at once
when they are disabled or demoted. The password travels with every
request, and it is the same one that reads the account's mail, so anywhere but localhost put
Remote Manager behind a reverse proxy that speaks HTTPS. That proxy can't ask for a username and
password of its own (HTTP Basic) as well: a request carries only one.

Remote Manager sends no security headers of its own; it expects to sit on localhost or behind a
reverse proxy that adds them. There are no CSRF tokens either: every change it
makes is a JSON `POST`, or a `PUT` or `DELETE`, none of which a page on another web site can
send to it. From a proxy it needs everything under `/jasper/` except `/jasper/api/`, plus
`/jasper/api/v1/admin/`; the rest of `/jasper/api/` is the open API below and can stay private.

Jasper answers only requests addressed to a host it knows, by the `Host` header: `localhost`,
`127.0.0.1` and `::1` unless `jasper.http.allowed-hosts` says otherwise. Anything else gets a
`403`. Reached by any other name or address, through a proxy that passes on its own `Host`, a
tunnel or a port forward, add that name to the list:

```hocon
jasper.http.allowed-hosts = ["localhost", "127.0.0.1", "::1", "mail.example.com"]
```

## TLS

Off by default. To turn it on, generate a self-signed certificate:

```bash
tools/generate-self-signed-cert.sh                 # add extra hostnames/IPs as arguments
```

It writes `certs/jasper.p12` (git-ignored), the server's key and certificate, and
`certs/jasper.crt`, the certificate of the authority that signed it and the one to trust on your
devices. It prints the config to add:

```hocon
jasper.imap.tls {
  enabled = true
  keystore = "/path/to/jasper/certs/jasper.p12"
  password = "..."
}
```

Or use PEM files, e.g. from [mkcert](https://github.com/FiloSottile/mkcert) (trusted by your
own machines) or Let's Encrypt (trusted by everything):

```hocon
jasper.imap.tls {
  enabled = true
  certificates = "/etc/letsencrypt/live/mail.example.com/fullchain.pem"
  private-key = "/etc/letsencrypt/live/mail.example.com/privkey.pem"
}
```

With TLS enabled:

- port `1143` offers **STARTTLS**, and port `1993` speaks **IMAPS** (implicit TLS); set
  `jasper.imap.imaps-bind = []` to turn off the latter
- SMTP uses the same certificate: port `1587` offers STARTTLS, and port `1465` is implicit TLS
  (`jasper.smtp.smtps-bind = []` turns that one off)
- passwords are refused until the connection is encrypted (`require-ssl`, which follows
  `tls.enabled` unless set explicitly), over IMAP and SMTP alike
- after renewing a certificate, `curl -X POST http://127.0.0.1:8080/jasper/api/v1/tls/reload`
  loads it without a restart

To let other machines on your LAN connect, bind to all interfaces:

```hocon
jasper.imap {
  bind = ["0.0.0.0:1143"]
  imaps-bind = ["0.0.0.0:1993"]
}
jasper.smtp {
  bind = ["0.0.0.0:1587"]
  smtps-bind = ["0.0.0.0:1465"]
}
```

Check it from the command line:

```bash
openssl s_client -connect 127.0.0.1:1993 -CAfile certs/jasper.crt -quiet
openssl s_client -connect 127.0.0.1:1143 -starttls imap -CAfile certs/jasper.crt -quiet
```

## Connect a mail client

| Setting | Without TLS | With TLS |
|---|---|---|
| Incoming server (IMAP) | `127.0.0.1`, port `1143` | your hostname or IP, port `1993` (or `1143`) |
| Connection security | None | SSL/TLS on `1993`, STARTTLS on `1143` |
| Authentication | Normal / cleartext password | Normal password |
| Username / password | from your config | from your config |
| Outgoing server (SMTP) | `127.0.0.1`, port `1587`, no security | your hostname or IP, port `1465` (SSL/TLS) or `1587` (STARTTLS) |
| Outgoing authentication | same username / password | same username / password |

For Apple Mail on iOS and macOS there's a shortcut: in Remote Manager, open the user and choose
the `<username>.mobileconfig` link (or fetch `/jasper/api/v1/users/<username>/mobileconfig`,
which needs no login: there is no password in it). Open that file on the device (AirDrop it, or
download it there) and install it from Settings; it fills in the servers, ports and username,
and asks for the password. It names the server by `jasper.imap.hello-name`, so set that to the
hostname or IP the device connects to (with TLS, one the certificate covers).

When the server's certificate isn't one devices trust already, the profile carries what they
need to trust, so the account and the certificate arrive in one file: the authority's
certificate from `tools/generate-self-signed-cert.sh` (`certs/jasper.crt`), or whichever
self-signed certificate the configured chain contains. A chain from a public authority such as
Let's Encrypt normally contains none, and needs none. On an iPhone or iPad one step is still by
hand: a certificate installed from a profile isn't trusted for TLS until you switch it on under
Settings > General > About > Certificate Trust Settings.

Trusting a certificate that way means trusting everything its key signs, for any site. The
script therefore signs the server's certificate with an authority made for the occasion and
throws that authority's key away, so the key left on the server can only ever speak for the mail
server. And because the profile is unsigned and says which certificate to trust, get it onto
the device by AirDrop or over HTTPS, not over plain HTTP across a network. The profile is unsigned,
which the device points out before installing it. Other clients, Thunderbird included, don't
read this format and are set up by hand.

Folders are labelled with their RFC 6154 special use (`\Sent`, `\Drafts`, `\Trash`, `\Junk`,
`\Archive`), so clients use the server's folders rather than creating "Sent Messages" or
"Deleted Items". To change which folder has which role, edit `jasper.mailboxes.special-use`
(and `mailboxes.defaults`, which lists the folders created for every user).

With a self-signed certificate, clients will warn on first connect. Thunderbird and Apple Mail
offer to trust it. On iOS, install the mail profile above (or `certs/jasper.crt` on its own),
then enable the certificate under Settings > General > About > Certificate Trust Settings.

**Sending only reaches Jasper's own users.** The outgoing server accepts every message, so the
client shows it as sent (and files its copy in Sent), but only recipients who are Jasper users
get it; mail for anyone else is discarded. See [Send it over SMTP](#send-it-over-smtp).

## Send email to users

There are two ways in: the HTTP API, for anything that can POST JSON or a raw message (scripts,
Home Assistant; see [API](#api) for examples), and SMTP, for anything that already knows how to
send email (cron, `msmtp`, devices). Mail from the outside world doesn't arrive: Jasper isn't an
MX and doesn't fetch from other accounts.

Every message Jasper delivers, however it came in, gets a header on top naming the server and
build that put it there, and when:

```text
X-Jasper-Delivered: by mail.example.com (Jasper 0.1, build 0bc0a3b); Sat, 12 Dec 2026 15:36:09 -0800
```

Mail sent over SMTP also has a `Received:` header naming the build, and messages Jasper writes
itself (the JSON API, its agents) say `X-Mailer: Jasper/0bc0a3b (+https://github.com/markkolich/jasper)`.

### Send it over SMTP

Port `1587` is a mail submission server. Log in as any Jasper user, then send to whoever you
like:

```bash
curl smtp://127.0.0.1:1587 --user 'mark:secret' \
  --mail-from cron@example.com --mail-rcpt mark --mail-rcpt alice@localhost \
  --upload-file message.eml
```

What happens to each recipient:

- **A Jasper user**: the message is appended to their INBOX, with a `Received:` header added,
  and any mail client idling on it is told straight away.
- **An agent's address**, such as `jasper` at a local domain: the agent handles it ([Agents](#agents)).
- **Anyone else**: the message is accepted and dropped. The sender is told `250`, exactly as if
  it had been sent. The server log has a line for each discarded message; nothing else does.

A recipient is a Jasper user when:

- the whole address is a username (`bob@example.com`, for a user with that username), or
- the part before the `@` is a username and the domain is listed in `jasper.smtp.local-domains`
  (default `["localhost"]`; an address with no domain, like `mark` above, counts as
  `@localhost`). Add your own, e.g. `local-domains = ["localhost", "example.com"]`, to have
  `mark@example.com` reach `mark`.

Other details:

- Logging in is required (`530` otherwise), with the same usernames and passwords as IMAP. The
  sender address is not checked against the login. Three wrong passwords close the connection.
- A login lasts only as long as the account is as it was: once it is disabled or deleted, the
  connection's next message gets `421` and the connection is closed.
- Messages over 25 MB are refused, as on the HTTP API.
- If every Jasper recipient is over quota the message is refused with `552`; if at least one
  has room it is accepted, and the log names who missed out.
- Set `jasper.smtp.bind = []` to turn the listener off.

Or speak IMAP by hand, the best way to learn the protocol:

```text
$ nc 127.0.0.1 1143
* OK JAMES IMAP4rev1 Server localhost is ready.
a1 LOGIN mark secret
a2 SELECT INBOX
a3 FETCH 1:* (FLAGS ENVELOPE)
a4 IDLE        ← now POST a message with curl and watch "* 2 EXISTS" arrive
DONE
a5 LOGOUT
```

Wait for each tagged reply before sending the next command: a command sent before LOGIN's reply
arrives is refused.

Set `org.apache.james.imapserver` to `DEBUG` in `logback.xml` to watch sessions in detail.

## Agents

An agent is an address that code answers instead of a mailbox. Mail sent over SMTP to
`<name>@<any local domain>` is handed to the agent of that name, which can do anything with it:
answer it, switch something on, ask an AI model. Agents are built into the server, not users: they
have no password and no mailbox, and their names are reserved, so a user can't be called after
one, on its own or at a local domain. Only SMTP reaches an agent; the HTTP API doesn't.

### Jasper's own agent

`jasper` at any local domain (`jasper@localhost`, say) is built into the server. It isn't a
user: it has no password and no mailbox, and its address is reserved: a user named `jasper`, or
`jasper` at a local domain, can be neither configured in `jasper.users` (the server won't start)
nor created in Remote Manager.

For now it answers every message sent to it over SMTP with a hello, put straight into the INBOX
of the user who logged in to send it, and threaded under the original. The message's `From`
plays no part: it is only what the mail client wrote, so a device or script that logs in with a
shared account gets the hello in that account's INBOX. Its replies are marked `Auto-Submitted:
auto-replied`, and it leaves unanswered any message that is marked that way itself, so it won't
loop with an auto-responder that follows RFC 3834. One that doesn't (a mail client rule that
answers every message, say) can still go back and forth with it, filling only the INBOX of the
account it logs in as. The HTTP API can't reach it: it has no `jasper` user to deliver to.

### Writing your own

An agent is one Java class, `components/agent/Agent`:

```java
public interface Agent {

    String getName();      // the part before the @: lower case, e.g. "lights"

    void onMessage(Username submitter, MailAddress address, byte[] message) throws Exception;

}
```

Jasper calls `onMessage` with the user who logged in to send the message (`submitter`), the address
it was sent to, and the message as the client sent it. Whatever an agent does, it should:

- **Decide who sent it by `submitter`, never by `From`.** `From` is only what the mail client
  wrote, and any logged-in user can write anyone's address there. Check `submitter` before an
  agent does anything that matters.
- **Return quickly.** The sender isn't told the message was accepted until every agent has
  returned, and a client that gives up sends it again. Do anything slow (a call to a device or an
  API) on a thread of its own; a virtual thread is enough.
- **Reply by delivering straight into the sender's INBOX.** Compose with `MessageComposer`, deliver
  with `MailDelivery`; nothing goes out over SMTP.
- **Mark replies `Auto-Submitted: auto-replied`, and leave automatic mail unanswered** (RFC 3834),
  so two auto-responders can't answer each other for ever.
- **Leave `message` alone.** The other agents are given the same bytes.

A small example, `lights@`, switches the living room lights through Home Assistant's REST API when
`mark` sends it a message whose subject is `on` or `off`, and answers with how it went. It leaves
alone anything else, and anything sent automatically:

```java
package jasper.components.agent;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import jakarta.mail.Flags;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.entities.api.request.v1.DeliverMessageRequest;
import jasper.entities.delivery.DeliveryTarget;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;
import org.apache.james.mime4j.dom.Header;
import org.apache.james.mime4j.message.DefaultMessageBuilder;
import org.apache.james.mime4j.message.DefaultMessageWriter;
import org.apache.james.mime4j.stream.Field;
import org.apache.james.mime4j.stream.MimeConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.Set;

/**
 * lights@: a message whose subject is "on" or "off" switches the living room lights through
 * Home Assistant, then says how it went. Anything else is left alone.
 */
public final class LightsAgent implements Agent {

    private static final Logger LOG = LoggerFactory.getLogger(LightsAgent.class);

    // Who may switch the lights. Checked against the login, never against From.
    private static final Set<String> ALLOWED = ImmutableSet.of("mark");

    private final MessageComposer messageComposer_;
    private final MailDelivery mailDelivery_;
    private final String homeDomain_;

    private final HttpClient http_ = HttpClient.newHttpClient();

    public LightsAgent(
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery,
            final String homeDomain) {
        messageComposer_ = messageComposer;
        mailDelivery_ = mailDelivery;
        homeDomain_ = homeDomain;
    }

    @Override
    public String getName() {
        return "lights";
    }

    @Override
    public void onMessage(
            final Username submitter,
            final MailAddress address,
            final byte[] message) throws Exception {
        if (!ALLOWED.contains(submitter.asString())) {
            return;
        }
        // The header only: reading stops at the blank line, however big the message.
        final DefaultMessageBuilder builder = new DefaultMessageBuilder();
        builder.setMimeEntityConfig(MimeConfig.PERMISSIVE);
        final Header header = builder.parseHeader(new ByteArrayInputStream(message));
        // Never act on, or answer, mail another program sent automatically (RFC 3834).
        final Field autoSubmitted = header.getField("Auto-Submitted");
        if (autoSubmitted != null && !"no".equalsIgnoreCase(autoSubmitted.getBody().split(";", 2)[0].trim())) {
            return;
        }
        final Field subject = header.getField("Subject");
        final String command = (subject == null) ? "" : subject.getBody().trim().toLowerCase(Locale.ROOT);
        if (!"on".equals(command) && !"off".equals(command)) {
            return;
        }
        // Return at once: the client waits on every agent before it hears "accepted".
        Thread.startVirtualThread(() -> switchLights(submitter, command));
    }

    private void switchLights(
            final Username submitter,
            final String command) {
        try {
            final HttpRequest request = HttpRequest.newBuilder(
                            URI.create("http://homeassistant.local:8123/api/services/light/turn_" + command))
                    .header("Authorization", "Bearer " + System.getenv("HA_TOKEN"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"entity_id\": \"light.living_room\"}"))
                    .build();
            final int status = http_.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            reply(submitter, "Living room lights: turned " + command + " (HTTP " + status + ").");
        } catch (final Exception e) {
            LOG.warn("Couldn't switch the lights for {}.", submitter.asString(), e);
        }
    }

    // Straight into the sender's INBOX, marked as an automatic reply (RFC 3834).
    private void reply(
            final Username user,
            final String text) throws Exception {
        final String to = user.hasDomainPart() ? user.asString() : user.asString() + "@" + homeDomain_;
        final DeliverMessageRequest reply = new DeliverMessageRequest(
                null, "Lights <lights@" + homeDomain_ + ">", ImmutableList.of(to), null, null,
                "Lights", text, null, ImmutableMap.of("Auto-Submitted", "auto-replied"), null, null);
        mailDelivery_.deliver(DefaultMessageWriter.asBytes(messageComposer_.compose(reply)), new Flags(),
                ImmutableList.of(new DeliveryTarget(user.asString(), null)));
    }

}
```

Register it where `AgentRegistry`'s constructor says "This is where to add another agent.":

```java
this(userRepository, localAddresses, ImmutableList.of(
        new JasperAgent(messageComposer, mailDelivery, homeDomain),
        new LightsAgent(messageComposer, mailDelivery, homeDomain)));
```

That's all: `lights@` now works at every local domain, and the name `lights` is reserved. Jasper
refuses to start if an agent's name isn't lower case, can't go before an `@`, or is taken twice.
Then, from a phone, a mail client, or the command line:

```bash
printf 'Subject: on\r\n\r\n' > on.eml
curl smtp://127.0.0.1:1587 --user mark --mail-from mark@localhost --mail-rcpt lights@localhost \
  --upload-file on.eml
```

An agent that answers with Claude has the same shape. On its own thread, `onMessage` sends the
message's text to the Claude API with Anthropic's Java SDK (`com.anthropic:anthropic-java`), and
delivers the answer as the reply. Keep the API key in the environment or Jasper's config, never in
a message. Check `submitter` before spending tokens on anyone's mail.

## API

Everything Remote Manager does, and the HTTP ways to put mail in, are JSON over HTTP under
`/jasper/api/v1` on Jasper's HTTP port (8080 unless `--port` says otherwise):

```
http://127.0.0.1:8080/jasper/api/v1
```

It comes in two parts:

- **The open API** has no authentication. It is for scripts and devices on the same machine: keep
  Jasper's HTTP port on localhost (below).
- **The admin API**, under `/api/v1/admin`, needs the username and password of a user with
  `admin = true` on every request, as HTTP Basic authentication (`curl -u mark` asks for the
  password).

A request with a body says what it is: `Content-Type: application/json`, or `message/rfc822` for
a raw message; anything else is a `415`. A username in a path may be percent-encoded
(`bob%40example.com`). Errors are JSON: `{"statusCode": 404, "message": "..."}`.

### Routes

| Method | Path | |
|---|---|---|
| `GET` | `/status` | listeners, TLS and connection counts |
| `POST` | `/messages` | compose a message from JSON and deliver it to users ([below](#send-mail-to-a-user)) |
| `POST` | `/users/{user}/mailboxes/{mailbox}/messages` | append a raw RFC 822 message to one mailbox |
| `GET` | `/users/{user}/mailboxes` | a user's mailboxes, with message counts |
| `GET` | `/users/{user}/mobileconfig` | the user's Apple configuration profile |
| `POST` | `/tls/reload` | read the TLS certificate again, without a restart |
| `GET` | `/admin/server` | what the Server page shows |
| `GET` | `/admin/users` | what the Users page shows |
| `GET` | `/admin/users/{user}` | one user: properties, quota, folders, open sessions |
| `GET` | `/admin/config` | what the Configuration page shows: every setting, and where it came from |
| `GET` | `/admin/diagnostics` | internals, the JVM, and JAMES's metrics |
| `GET` | `/admin/users/{user}/mobileconfig` | the profile again, behind the login |
| `POST` | `/admin/users` | create a user: `{"username", "fullName", "password", "admin"}` |
| `PUT` | `/admin/users/{user}` | `{"fullName", "enabled", "admin"}` |
| `PUT` | `/admin/users/{user}/quota` | `{"storageMegabytes", "messages"}`; `null` is unlimited |
| `POST` | `/admin/users/{user}/test-message` | Jasper's own agent writes to the user; body `{}` |
| `DELETE` | `/admin/users/{user}/sessions` | disconnect the user's mail clients |
| `DELETE` | `/admin/users/{user}` | delete the user and all of their mail |
| `DELETE` | `/admin/messages` | delete every message of every user; the folders stay |

The first six are the open API; the rest need an administrator.

### Send mail to a user

`POST /api/v1/messages` writes the message for you and puts it in one or more users' mailboxes.
The simplest:

```bash
curl -H 'Content-Type: application/json' http://127.0.0.1:8080/jasper/api/v1/messages -d '{
  "deliverTo": [{"user": "mark"}],
  "from": "Backups <backup@example.com>",
  "subject": "Backup finished",
  "text": "412 files, 38 GB, 14 minutes."
}'
```

To several users at once, one of them into a folder other than INBOX, flagged so it stands out:

```bash
curl -H 'Content-Type: application/json' http://127.0.0.1:8080/jasper/api/v1/messages -d '{
  "deliverTo": [{"user": "mark"}, {"user": "alice", "mailbox": "Archive"}],
  "from": "Home Assistant <ha@example.com>",
  "to": ["mark@example.com", "alice@example.com"],
  "subject": "Garage door is open",
  "text": "The garage door has been open for 10 minutes.",
  "flags": ["\\Flagged"]
}'
```

With an HTML version, for mail clients that show it:

```bash
curl -H 'Content-Type: application/json' http://127.0.0.1:8080/jasper/api/v1/messages -d '{
  "deliverTo": [{"user": "mark"}],
  "from": "Router <router@example.com>",
  "subject": "Weekly traffic",
  "text": "Down 182 GB, up 21 GB.",
  "html": "<p>Down <b>182 GB</b>, up <b>21 GB</b>.</p>"
}'
```

With a file attached. Attachments travel as base64, which the shell can produce in place (on
macOS and Linux alike):

```bash
curl -H 'Content-Type: application/json' http://127.0.0.1:8080/jasper/api/v1/messages -d @- <<EOF
{
  "deliverTo": [{"user": "mark"}],
  "from": "Scanner <scanner@example.com>",
  "subject": "Your scan",
  "text": "The scan is attached.",
  "attachments": [{"filename": "scan.pdf", "content": "$(base64 < scan.pdf | tr -d '\n')"}]
}
EOF
```

A message that already exists as a file (`.eml`) goes into one mailbox as it is, but for the
`X-Jasper-Delivered` header on top. Its lines must end in CRLF, as a mail client writes them:
a file with bare LF line endings is stored without a readable header.

```bash
curl -H 'Content-Type: message/rfc822' --data-binary @message.eml \
  http://127.0.0.1:8080/jasper/api/v1/users/mark/mailboxes/INBOX/messages
```

The fields of `POST /api/v1/messages`:

| Field | | |
|---|---|---|
| `deliverTo` | required | `[{"user": "...", "mailbox": "..."}]`; `mailbox` defaults to `INBOX`. This is the envelope: where the message lands. |
| `from` | required | `"Name <address>"` or a bare address |
| `to`, `cc` | | lists of addresses; headers only, they don't affect delivery |
| `replyTo`, `subject` | | strings; non-ASCII is fine |
| `text`, `html` | | either or both (both → `multipart/alternative`) |
| `attachments` | | `[{"filename": "report.pdf", "content": "<base64>", "contentType": "application/pdf"}]`; `contentType` is guessed from the filename when omitted |
| `headers` | | extra headers, e.g. `{"X-Integration": "backup"}`; may override `Date`, `Message-ID` and `X-Mailer`, not `From`/`To`/`Subject`/`Content-*` |
| `flags` | | e.g. `["\\Seen", "\\Flagged", "$Important"]`: deliver as already read, starred, or with a keyword |

```json
{"messageId": "<Mime4j.0.85ded6a8...@localhost>", "size": 332,
 "deliveries": [{"user": "mark", "mailbox": "INBOX", "delivered": true, "uid": 1}, ...]}
```

- **201**: delivered everywhere.
- **207**: delivered to some mailboxes, not others; only a full quota causes this, and each
  entry in `deliveries` says which.
- **507**: every recipient is over quota.
- **404**: an unknown user or mailbox. Nothing is delivered, even to the valid targets.
- **400**: invalid input, with a message that says what to fix.
- **413**: over 25 MB once composed.

### Admin examples

```bash
# Create a user, then cap their mailbox at 500 MB.
curl -u mark -H 'Content-Type: application/json' http://127.0.0.1:8080/jasper/api/v1/admin/users \
  -d '{"username": "alice", "fullName": "Alice", "password": "a long password", "admin": false}'
curl -u mark -X PUT -H 'Content-Type: application/json' \
  http://127.0.0.1:8080/jasper/api/v1/admin/users/alice/quota -d '{"storageMegabytes": 500, "messages": null}'

# Every user, with their usage; then one of them in detail.
curl -u mark http://127.0.0.1:8080/jasper/api/v1/admin/users
curl -u mark http://127.0.0.1:8080/jasper/api/v1/admin/users/alice

# Have Jasper's own agent write to a user, as Remote Manager's Send test button does.
curl -u mark -H 'Content-Type: application/json' -d '{}' \
  http://127.0.0.1:8080/jasper/api/v1/admin/users/alice/test-message

# A user's mail profile, saved as alice.mobileconfig.
curl -u mark -O -J http://127.0.0.1:8080/jasper/api/v1/admin/users/alice/mobileconfig

# Delete every message of every user (the folders stay).
curl -u mark -X DELETE http://127.0.0.1:8080/jasper/api/v1/admin/messages
```

### Security

The HTTP API outside `/api/v1/admin` has no authentication: keep Jetty on localhost, or put
access control in a reverse proxy, if integrations on other machines call it. What it does
insist on is the `Content-Type` shown above (`application/json`, or `message/rfc822` for a raw
message; anything else is a `415`): a web page open in a browser on the same machine can post
forms and plain text to localhost, but not those. One gap remains: `POST /api/v1/tls/reload`
takes no body and makes no such check (all it does is read the certificate again). DNS
rebinding, where a page points a host name of its own at 127.0.0.1 to call the API as its own
site, is refused: its requests still carry that name, which isn't in `jasper.http.allowed-hosts`
(see Remote Manager, above).

## Thanks

Jasper stands on the [Apache JAMES](https://james.apache.org/) project: its IMAP and SMTP protocol
handlers and its mailbox store do the real work here. Thank you to everyone who builds and
maintains it.

## Licensing

Copyright (c) 2027 <a href="https://mark.koli.ch">Mark S. Kolich</a>.

All code in this project is freely available for use and redistribution under the
<a href="https://opensource.org/license/mit">MIT License</a>.

See [LICENSE](LICENSE) for details.
