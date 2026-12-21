/*
 * Copyright (c) 2027 Mark S. Kolich
 * https://mark.koli.ch
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package jasper;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import org.apache.commons.net.imap.IMAPClient;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server with TLS disabled: plain text IMAP via both a real client library and raw
 * protocol lines, plus the HTTP admin API.
 */
public final class JasperEndToEndTest extends AbstractEndToEndTest {

    private static final int SOCKET_TIMEOUT_MS = 10_000;

    /**
     * The special-use folders configured in application.conf, and their RFC 6154 attributes.
     */
    private static final Map<String, String> SPECIAL_USE = Map.of(
            "Sent", "\\Sent",
            "Drafts", "\\Drafts",
            "Trash", "\\Trash",
            "Junk", "\\Junk",
            "Archive", "\\Archive");

    private static final Pattern LIST_RESPONSE =
            Pattern.compile("^\\* X?LIST \\(([^)]*)\\) \"[^\"]*\" \"?([^\"]*)\"?$");

    public JasperEndToEndTest() {
        super("jasper-test.conf");
    }

    @Test
    public void statusReportsImapListenerAndUsersTest() throws Exception {
        final JsonNode status = getJson("/status");

        assertEquals(2, status.path("users").asInt());
        assertTrue(imapPort_ > 0);
        assertFalse(status.path("imap").path("startTls").asBoolean());
        assertFalse(status.path("imap").path("requireSsl").asBoolean());
        // No IMAPS listener without TLS, even though imaps-bind has a default.
        assertTrue(status.path("imap").path("imapsListenAddresses").isEmpty());
    }

    @Test
    public void defaultMailboxesAreProvisionedTest() throws Exception {
        final JsonNode mailboxes = getJson("/users/bob@example.com/mailboxes").path("mailboxes");

        final List<String> names = Lists.newArrayList();
        for (final JsonNode m : mailboxes) {
            final String name = m.path("name").asText();
            names.add(name);
        }

        assertTrue(names.containsAll(List.of("INBOX", "Sent", "Drafts", "Trash", "Junk", "Archive")), names::toString);
    }

    @Test
    public void unknownUserIsNotFoundTest() throws Exception {
        final HttpResponse<String> response = get("/users/mallory/mailboxes");

        assertEquals(404, response.statusCode());
        assertEquals(404, MAPPER.readTree(response.body()).path("statusCode").asInt());
    }

    /**
     * Without TLS the profile points Apple Mail at the plain text listeners. A user whose
     * username isn't an address sends as that username at the first local domain.
     */
    @Test
    public void mobileconfigDescribesTheAccountTest() throws Exception {
        final HttpResponse<String> response = get("/users/alice/mobileconfig");
        assertEquals(200, response.statusCode(), response.body());
        assertEquals("application/x-apple-aspen-config; charset=utf-8",
                response.headers().firstValue("Content-Type").orElse(""));
        assertEquals("attachment; filename=\"alice.mobileconfig\"",
                response.headers().firstValue("Content-Disposition").orElse(""));

        final Map<String, String> account = MailProfiles.accountPayload(response.body());
        assertEquals("EmailTypeIMAP", account.get("EmailAccountType"));
        assertEquals("Alice Admin", account.get("EmailAccountName"));
        assertEquals("alice@localhost", account.get("EmailAddress"));
        assertEquals("alice", account.get("IncomingMailServerUsername"));
        assertEquals("localhost", account.get("IncomingMailServerHostName"));
        assertEquals(String.valueOf(imapPort_), account.get("IncomingMailServerPortNumber"));
        assertEquals("false", account.get("IncomingMailServerUseSSL"));
        assertEquals("localhost", account.get("OutgoingMailServerHostName"));
        assertEquals(String.valueOf(smtpPort_), account.get("OutgoingMailServerPortNumber"));
        assertEquals("false", account.get("OutgoingMailServerUseSSL"));
        assertEquals("true", account.get("OutgoingPasswordSameAsIncomingPassword"));
        // The device asks for the password; it is never in the file.
        assertFalse(account.containsKey("IncomingPassword"));
        assertFalse(account.containsKey("OutgoingPassword"));
        // Without TLS there is no certificate to bring along.
        assertTrue(MailProfiles.certificate(response.body()).isEmpty());

        // An address as a username is the address, and names the file with what a file name keeps.
        final HttpResponse<String> bob = get("/users/bob%40example.com/mobileconfig");
        assertEquals("attachment; filename=\"bob_example_com.mobileconfig\"",
                bob.headers().firstValue("Content-Disposition").orElse(""));
        assertEquals("bob@example.com", MailProfiles.accountPayload(bob.body()).get("EmailAddress"));
        assertEquals("bob@example.com", MailProfiles.accountPayload(bob.body()).get("EmailAccountName"));

        assertEquals(404, get("/users/nobody/mobileconfig").statusCode());
        assertEquals(404, get("/users/a@b@c/mobileconfig").statusCode());
    }

    @Test
    public void tlsReloadIsRejectedWhenTlsIsDisabledTest() throws Exception {
        assertEquals(409, post("/tls/reload", "").statusCode());
    }

    @Test
    public void wrongPasswordIsRejectedTest() throws Exception {
        final IMAPClient client = connect();
        try {
            assertFalse(client.login("alice", "not-the-password"));
        } finally {
            client.disconnect();
        }
    }

    @Test
    public void messageAppendedOverHttpIsVisibleOverImapTest() throws Exception {
        final String subject = "Hello from the HTTP API " + System.nanoTime();
        final JsonNode appended = appendMessage("alice", "Archive", subject);
        assertEquals("Archive", appended.path("mailbox").asText());

        final IMAPClient client = connect();
        try {
            assertTrue(client.login("alice", PASSWORD), client.getReplyString());
            assertTrue(client.select("Archive"), client.getReplyString());

            assertTrue(client.search("SUBJECT \"" + subject + "\""), client.getReplyString());
            final String uid = client.getReplyString().lines()
                    .filter(l -> l.startsWith("* SEARCH "))
                    .findFirst()
                    .map(l -> l.substring("* SEARCH ".length()).trim())
                    .orElse(null);
            assertNotNull(uid, client.getReplyString());

            assertTrue(client.fetch(uid, "(BODY.PEEK[HEADER.FIELDS (SUBJECT)])"), client.getReplyString());
            assertTrue(client.getReplyString().contains(subject), client.getReplyString());

            assertTrue(client.logout());
        } finally {
            client.disconnect();
        }
    }

    @Test
    public void messageAppendedOverImapIsCountedOverHttpTest() throws Exception {
        final IMAPClient client = connect();
        try {
            assertTrue(client.login("alice", PASSWORD), client.getReplyString());
            final long before = countMessages("alice", "Drafts");

            assertTrue(client.append("Drafts", "(\\Draft)", null, rfc822("A draft")), client.getReplyString());

            assertEquals(before + 1, countMessages("alice", "Drafts"));
            assertTrue(client.logout());
        } finally {
            client.disconnect();
        }
    }

    /**
     * IDLE (RFC 2177) is how clients get "push" mail: the server tells an idling session about
     * new messages the moment they land, via the JAMES event bus.
     */
    @Test
    public void idlingSessionIsNotifiedOfNewMailTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            assertTrue(imap.getGreeting().startsWith("* OK"));
            imap.ok("a1", "LOGIN bob@example.com " + PASSWORD);
            imap.ok("a2", "SELECT INBOX");
            imap.send("a3 IDLE");
            imap.readUntil(line -> line.startsWith("+ "));

            appendMessage("bob@example.com", "INBOX", "You've got mail");

            imap.readUntil(line -> line.endsWith(" EXISTS"));
            imap.send("DONE");
            imap.readUntil(line -> line.startsWith("a3 OK"));
            imap.ok("a4", "LOGOUT");
        }
    }

    /**
     * RFC 6154: special-use attributes appear even in a plain LIST, which is all many clients
     * send. INBOX has none (RFC 6154 defines no INBOX attribute).
     */
    @Test
    public void plainListIncludesSpecialUseAttributesTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN alice " + PASSWORD);
            final Map<String, String> attributes = listAttributes(imap.ok("a2", "LIST \"\" \"*\""));

            assertEquals(SPECIAL_USE.keySet(), specialUseNames(attributes), attributes::toString);
            SPECIAL_USE.forEach((name, attribute) ->
                    assertTrue(attributes.get(name).contains(attribute), attributes::toString));
            assertEquals("\\HasNoChildren", attributes.get("INBOX"));
        }
    }

    @Test
    public void specialUseSelectionOptionListsOnlySpecialUseMailboxesTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN alice " + PASSWORD);
            final Map<String, String> attributes = listAttributes(imap.ok("a2", "LIST (SPECIAL-USE) \"\" \"*\""));

            assertEquals(SPECIAL_USE.keySet(), attributes.keySet(), attributes::toString);
        }
    }

    @Test
    public void specialUseReturnOptionIncludesSpecialUseAttributesTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN alice " + PASSWORD);
            final Map<String, String> attributes =
                    listAttributes(imap.ok("a2", "LIST \"\" \"*\" RETURN (SPECIAL-USE)"));

            SPECIAL_USE.forEach((name, attribute) ->
                    assertTrue(attributes.get(name).contains(attribute), attributes::toString));
        }
    }

    /**
     * XLIST is Gmail's pre-RFC 6154 extension, still spoken by some older clients; its
     * attribute names differ ("\Inbox", "\Spam").
     */
    @Test
    public void xlistUsesLegacyAttributeNamesTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN alice " + PASSWORD);
            final Map<String, String> attributes = listAttributes(imap.ok("a2", "XLIST \"\" \"*\""));

            assertTrue(attributes.get("INBOX").contains("\\Inbox"), attributes::toString);
            assertTrue(attributes.get("Junk").contains("\\Spam"), attributes::toString);
            assertTrue(attributes.get("Sent").contains("\\Sent"), attributes::toString);
        }
    }

    @Test
    public void mailboxListingReportsSpecialUseTest() throws Exception {
        final Map<String, String> specialUse = Maps.newHashMap();
        for (final JsonNode m : getJson("/users/alice/mailboxes").path("mailboxes")) {
            final String name = m.path("name").asText();
            final String attribute = m.path("specialUse").asText(null);
            specialUse.put(name, attribute);
        }

        SPECIAL_USE.forEach((name, attribute) -> assertEquals(attribute, specialUse.get(name)));
        assertNull(specialUse.get("INBOX"));
    }

    /**
     * A request addressed to a host not in {@code jasper.http.allowed-hosts}, as a page that
     * pointed its own name at Jasper sends: a 403 with a JSON error, before the route runs. The
     * JDK's HTTP client won't send a Host of our choosing, so this one is written by hand.
     */
    @Test
    public void requestToAnotherHostIsRefusedTest() throws Exception {
        // An open route, an admin route and the page (the host is checked before the login, so no
        // prompt), and a POST sent as plain text (before its Content-Type).
        for (final String request : new String[] {"GET /jasper/api/v1/status", "GET /jasper/api/v1/admin/users",
                "GET /jasper/users", "POST /jasper/api/v1/messages"}) {
            final String response = sendToAnotherHost(request);
            assertTrue(response.startsWith("HTTP/1.1 403 "), request + ": " + response);
            assertTrue(response.contains("\"message\":\"Invalid Host\""), response);
            assertFalse(response.contains("allowed-hosts"), response);
            assertFalse(response.toLowerCase(Locale.ROOT).contains("www-authenticate"), response);
        }
    }

    /**
     * Sends {@code request} ("GET /jasper/api/v1/status", say) addressed to foobar.example, and
     * answers the whole response.
     */
    private String sendToAnotherHost(
            final String request) throws Exception {
        final URI api = URI.create(apiBaseUri_);
        final String message = request + " HTTP/1.1\r\n"
                + "Host: foobar.example:" + api.getPort() + "\r\n"
                + "Content-Type: text/plain\r\n"
                + "Content-Length: 0\r\n"
                + "Connection: close\r\n\r\n";
        try (Socket socket = new Socket(api.getHost(), api.getPort())) {
            // Fails instead of hanging should the server ever keep the connection open.
            socket.setSoTimeout(10_000);
            final OutputStream out = socket.getOutputStream();
            out.write(message.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            final InputStream in = socket.getInputStream();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // Helpers

    /**
     * Parses untagged LIST/XLIST responses, e.g. {@code * LIST (\HasNoChildren \Sent) "." "Sent"},
     * into mailbox name to attribute list.
     */
    private static Map<String, String> listAttributes(
            final List<String> lines) {
        final Map<String, String> attributes = Maps.newHashMap();
        for (final String line : lines) {
            final Matcher matcher = LIST_RESPONSE.matcher(line);
            if (matcher.matches()) {
                attributes.put(matcher.group(2), matcher.group(1));
            }
        }

        return attributes;
    }

    private static Set<String> specialUseNames(
            final Map<String, String> attributes) {
        return attributes.entrySet().stream()
                .filter(e -> SPECIAL_USE.values().stream().anyMatch(a -> e.getValue().contains(a)))
                .map(Map.Entry::getKey)
                .collect(ImmutableSet.toImmutableSet());
    }

    private IMAPClient connect() throws Exception {
        final IMAPClient client = new IMAPClient();
        client.setDefaultTimeout(SOCKET_TIMEOUT_MS);
        client.connect("127.0.0.1", imapPort_);

        return client;
    }

}
