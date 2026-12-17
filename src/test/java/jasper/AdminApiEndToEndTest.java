/*
 * Copyright (c) 2026 Mark S. Kolich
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
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.net.imap.IMAPClient;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The admin API ({@code /api/v1/admin}) that Remote Manager's front end is drawn from and makes
 * its changes through, driven like the front end does: JSON, with an administrator's username
 * and password on every request. Every account change is verified from the outside, over real IMAP connections.
 */
public final class AdminApiEndToEndTest extends AbstractAdminApiEndToEndTest {

    // Pages

    @Test
    public void adminCanLoadEveryPagesRecordTest() throws Exception {
        final JsonNode server = json(send(ADMIN, "GET", "/admin/server", null));
        assertEquals("localhost", server.path("serverName").asText());
        assertEquals("127.0.0.1:" + imapPort_, server.path("imapListeners").get(0).asText());
        assertEquals("127.0.0.1:" + smtpPort_, server.path("smtpListeners").get(0).asText());
        assertTrue(server.path("users").asInt() >= 2);

        final JsonNode usersPage = json(send(ADMIN, "GET", "/admin/users", null));
        // Jasper's own agent is listed alongside, at the first local domain.
        assertEquals("jasper", usersPage.path("agents").get(0).path("name").asText(), usersPage.toString());
        assertEquals("jasper@localhost", usersPage.path("agents").get(0).path("address").asText());
        final JsonNode users = usersPage.path("users");
        assertEquals("Alice Admin", find(users, "alice").path("fullName").asText());
        // A username that is an address is the address; any other is at the first local domain.
        assertEquals("alice@localhost", find(users, "alice").path("address").asText());
        assertEquals("bob@example.com", find(users, "bob@example.com").path("address").asText());
        assertTrue(find(users, "alice").path("admin").asBoolean());
        assertFalse(find(users, "bob@example.com").path("admin").asBoolean());
        assertEquals("Unlimited", find(users, "bob@example.com").path("storageLimit").asText());

        // A username arrives percent-encoded from the front end, or as written from a script.
        for (final String path : List.of("/admin/users/bob@example.com", "/admin/users/bob%40example.com")) {
            final JsonNode bob = json(send(ADMIN, "GET", path, null));
            assertEquals("bob@example.com", bob.path("username").asText(), path);
            assertFalse(bob.path("self").asBoolean(), path);
            assertEquals(-1, bob.path("quota").path("storagePercent").asInt(), path);
            assertTrue(bob.path("quota").path("storageLimitMegabytes").isMissingNode(), path);
            assertTrue(bob.path("sessions").isArray(), path);
        }

        assertTrue(json(send(ADMIN, "GET", "/admin/users/alice", null)).path("self").asBoolean());

        assertEquals(404, send(ADMIN, "GET", "/admin/users/nobody", null).statusCode());

        // Logging in over IMAP once makes sure JAMES has timed at least one command.
        assertTrue(canLogIn("alice", PASSWORD));
        final JsonNode diagnostics = json(send(ADMIN, "GET", "/admin/diagnostics", null));
        assertEquals("localhost", label(diagnostics.path("server"), "Local domains"));
        assertEquals("jasper@ at each local domain", label(diagnostics.path("server"), "Mail agents"));
        assertTrue(label(diagnostics.path("mail"), "Users").startsWith(users.size() + " ("),
                diagnostics.path("mail").toString());
        assertTrue(label(diagnostics.path("jvm"), "Heap").contains(" max"), diagnostics.path("jvm").toString());
        boolean timed = false;
        for (final JsonNode metric : diagnostics.path("metrics")) {
            final String type = metric.path("type").asText();
            timed |= "timer".equals(type) && metric.path("count").asLong() > 0;
        }

        assertTrue(timed, diagnostics.path("metrics").toString());
    }

    /**
     * The configuration page lists every setting, with where it came from, and never a secret:
     * users appear by name, without their password hashes.
     */
    @Test
    public void configurationPageShowsTheSettingsTest() throws Exception {
        final HttpResponse<String> response = send(ADMIN, "GET", "/admin/config", null);
        assertEquals(200, response.statusCode(), response.body());

        final JsonNode configuration = json(response);
        final JsonNode helloName = setting(configuration, "jasper.imap.hello-name");
        assertEquals("localhost", helloName.path("value").asText());
        assertEquals("default", helloName.path("source").asText());

        final JsonNode users = setting(configuration, "jasper.users");
        assertEquals("2: alice, bob@example.com", users.path("value").asText());
        assertEquals("jasper-test.conf", users.path("source").asText());
        assertFalse(response.body().contains("$2a$"), response.body());
    }

    /**
     * Remote Manager links to a user's mail profile under the admin API, where it needs an
     * administrator like everything else there.
     */
    @Test
    public void mailProfileIsAlsoServedToAdministratorsTest() throws Exception {
        assertEquals(401, send(null, "GET", "/admin/users/alice/mobileconfig", null).statusCode());

        final HttpResponse<String> profile = send(ADMIN, "GET", "/admin/users/alice/mobileconfig", null);
        assertEquals(200, profile.statusCode(), profile.body());
        assertEquals("alice", MailProfiles.accountPayload(profile.body()).get("IncomingMailServerUsername"));
        assertEquals(profile.body(), get("/users/alice/mobileconfig").body());
    }

    // Accounts

    @Test
    public void createdUserCanLogInOverImapAndHasDefaultFoldersTest() throws Exception {
        final HttpResponse<String> created = send(ADMIN, "POST", "/admin/users", newUser("carol", "Carol"));
        assertEquals(201, created.statusCode(), created.body());
        assertEquals("carol", MAPPER.readTree(created.body()).path("username").asText());

        assertTrue(canLogIn("carol", USER_PASSWORD));
        final JsonNode carol = json(send(ADMIN, "GET", "/admin/users/carol", null));
        assertEquals("Carol", carol.path("fullName").asText());
        final String mailboxes = carol.path("mailboxes").toString();
        assertTrue(mailboxes.contains("\"Sent\"") && mailboxes.contains("\\\\Junk"), mailboxes);
    }

    @Test
    public void invalidNewUsersAreRejectedTest() throws Exception {
        final HttpResponse<String> taken = send(ADMIN, "POST", "/admin/users", newUser("bob@example.com", null));
        assertEquals(400, taken.statusCode(), taken.body());
        assertTrue(taken.body().contains("already exists"), taken.body());

        assertEquals(400, send(ADMIN, "POST", "/admin/users", newUser("has space", null)).statusCode());
        // Jasper's own mail agent, in any capitals, on its own or at a local domain.
        for (final String reserved : List.of("jasper", "Jasper", "jasper@localhost")) {
            final HttpResponse<String> refused = send(ADMIN, "POST", "/admin/users", newUser(reserved, null));
            assertEquals(400, refused.statusCode(), reserved);
            assertTrue(refused.body().contains("reserved"), refused.body());
        }

        final ObjectNode shortPassword = newUser("erin", null).put("password", "short");
        assertEquals(400, send(ADMIN, "POST", "/admin/users", shortPassword).statusCode());
        assertEquals(400, send(ADMIN, "POST", "/admin/users",
                MAPPER.createObjectNode().put("username", "erin")).statusCode());
        assertFalse(canLogIn("erin", USER_PASSWORD));
    }

    @Test
    public void disablingUserDisconnectsAndBlocksImapTest() throws Exception {
        createUser("dan");

        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN dan " + USER_PASSWORD);

            final HttpResponse<String> disabled = send(ADMIN, "PUT", "/admin/users/dan", general("Dan", false, false));
            assertEquals(200, disabled.statusCode(), disabled.body());

            assertTrue(isDisconnected(imap));
        }

        assertFalse(canLogIn("dan", USER_PASSWORD));
        assertFalse(json(send(ADMIN, "GET", "/admin/users/dan", null)).path("enabled").asBoolean());

        assertEquals(200, send(ADMIN, "PUT", "/admin/users/dan", general("Dan", true, false)).statusCode());
        assertTrue(canLogIn("dan", USER_PASSWORD));
    }

    /**
     * Leaving a property out must not read as "false", which would disable or demote the user.
     */
    @Test
    public void generalPropertiesMustAllBeGivenTest() throws Exception {
        createUser("kim");

        assertEquals(400, send(ADMIN, "PUT", "/admin/users/kim",
                MAPPER.createObjectNode().put("fullName", "Kim")).statusCode());
        assertEquals(400, send(ADMIN, "PUT", "/admin/users/kim",
                MAPPER.createObjectNode().put("enabled", true)).statusCode());
        assertTrue(canLogIn("kim", USER_PASSWORD));
    }

    /**
     * Quotas are enforced by JAMES itself: over IMAP an APPEND past the limit fails with the
     * OVERQUOTA response code (RFC 5530), and over the HTTP API with 507 Insufficient Storage.
     */
    @Test
    public void messageQuotaIsEnforcedTest() throws Exception {
        createUser("gina");

        assertEquals(400, send(ADMIN, "PUT", "/admin/users/gina/quota",
                MAPPER.createObjectNode().put("messages", "lots")).statusCode());
        assertEquals(400, send(ADMIN, "PUT", "/admin/users/gina/quota",
                MAPPER.createObjectNode().put("messages", -1)).statusCode());
        setMessageQuota("gina", 1L);

        appendMessage("gina", "INBOX", "The only one that fits");
        assertEquals(507, post("/users/gina/mailboxes/INBOX/messages", RFC822, rfc822("One too many")).statusCode());

        final JsonNode quota = json(send(ADMIN, "GET", "/admin/users/gina", null)).path("quota");
        assertEquals(100, quota.path("messagesPercent").asInt());
        assertEquals(1, quota.path("messagesLimitValue").asInt());

        final IMAPClient client = new IMAPClient();
        client.setDefaultTimeout(SOCKET_TIMEOUT_MS);
        client.connect("127.0.0.1", imapPort_);
        try {
            assertTrue(client.login("gina", USER_PASSWORD));
            assertFalse(client.append("INBOX", null, null, rfc822("Also too many")));
            assertTrue(client.getReplyString().contains("OVERQUOTA"), client.getReplyString());
        } finally {
            client.disconnect();
        }

        // Clearing the limit lets mail in again.
        setMessageQuota("gina", null);
        appendMessage("gina", "INBOX", "Room again");
    }

    @Test
    public void disconnectingClosesTheUsersImapSessionsTest() throws Exception {
        createUser("lee");

        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN lee " + USER_PASSWORD);
            assertEquals(1, json(send(ADMIN, "GET", "/admin/users/lee", null)).path("sessions").size());

            assertEquals(200, send(ADMIN, "DELETE", "/admin/users/lee/sessions", null).statusCode());
            assertTrue(isDisconnected(imap));
        }

        // Only kicked out, not locked out.
        assertTrue(canLogIn("lee", USER_PASSWORD));
    }

    @Test
    public void deletingUserRemovesTheAccountTest() throws Exception {
        createUser("hank");
        appendMessage("hank", "INBOX", "Soon to be gone");

        final HttpResponse<String> deleted = send(ADMIN, "DELETE", "/admin/users/hank", null);
        assertEquals(200, deleted.statusCode(), deleted.body());

        assertFalse(canLogIn("hank", USER_PASSWORD));
        assertEquals(404, send(ADMIN, "GET", "/admin/users/hank", null).statusCode());
        assertFalse(send(ADMIN, "GET", "/admin/users", null).body().contains("hank"));
        assertEquals(404, send(ADMIN, "DELETE", "/admin/users/hank", null).statusCode());
    }

    /**
     * Jasper's own agent writes to the user: unread, in their INBOX, from {@code jasper} at the
     * first local domain, so that replying to it reaches the agent.
     */
    @Test
    public void jasperSendsATestMessageTest() throws Exception {
        createUser("tara");
        assertEquals(0, countMessages("tara", "INBOX"));

        final HttpResponse<String> sent = send(ADMIN, "POST", "/admin/users/tara/test-message",
                MAPPER.createObjectNode());
        assertEquals(200, sent.statusCode(), sent.body());
        assertEquals(1, countMessages("tara", "INBOX"));

        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN tara " + USER_PASSWORD);
            imap.ok("a2", "SELECT INBOX");
            final String message = String.join("\n", imap.ok("a3", "FETCH 1 (FLAGS BODY.PEEK[])"));
            assertTrue(message.contains("From: Jasper <jasper@localhost>"), message);
            assertTrue(message.contains("To: tara@localhost"), message);
            assertTrue(message.contains("Subject: Test message from Jasper"), message);
            assertTrue(message.contains("Auto-Submitted: auto-generated"), message);
            assertTrue(message.contains("sent from Remote Manager by alice"), message);
            assertFalse(message.contains("\\Seen"), message);
        }

        // A POST like any other: JSON only, and for a user who exists.
        assertEquals(415, send(ADMIN, "POST", "/admin/users/tara/test-message", "text/plain", "{}").statusCode());
        assertEquals(404, send(ADMIN, "POST", "/admin/users/nobody/test-message",
                MAPPER.createObjectNode()).statusCode());
        assertEquals(1, countMessages("tara", "INBOX"));
    }

    /**
     * Every message of every user goes, in every folder; the folders stay, and mail arrives
     * in them again straight after.
     */
    @Test
    public void deletingAllMailEmptiesEveryMailboxButKeepsThemTest() throws Exception {
        appendMessage("alice", "INBOX", "One");
        appendMessage("alice", "Archive", "Two");
        appendMessage("bob@example.com", "INBOX", "Three");
        final int folders = getJson("/users/alice/mailboxes").path("mailboxes").size();

        final HttpResponse<String> deleted = send(ADMIN, "DELETE", "/admin/messages", null);
        assertEquals(200, deleted.statusCode(), deleted.body());
        final JsonNode cleared = MAPPER.readTree(deleted.body());
        assertTrue(cleared.path("messages").asLong() >= 3, deleted.body());
        assertTrue(cleared.path("users").asInt() >= 2, deleted.body());
        // alice's INBOX and Archive, and bob's INBOX: only folders that held mail count.
        assertTrue(cleared.path("mailboxes").asInt() >= 3, deleted.body());

        assertEquals(0, totalMessages("alice"));
        assertEquals(0, totalMessages("bob@example.com"));
        assertEquals(folders, getJson("/users/alice/mailboxes").path("mailboxes").size());
        // Deleted the way a client's EXPUNGE does, so quota usage follows.
        final JsonNode quota = json(send(ADMIN, "GET", "/admin/users/alice", null)).path("quota");
        assertEquals(0, quota.path("messagesUsed").asLong(), quota.toString());

        appendMessage("alice", "INBOX", "Afterwards");
        assertEquals(1, totalMessages("alice"));
    }

    @Test
    public void adminCannotLockThemselvesOutTest() throws Exception {
        assertEquals(400, send(ADMIN, "PUT", "/admin/users/alice", general("Alice", false, true)).statusCode());
        assertEquals(400, send(ADMIN, "PUT", "/admin/users/alice", general("Alice", true, false)).statusCode());
        assertEquals(400, send(ADMIN, "DELETE", "/admin/users/alice", null).statusCode());
        assertEquals(200, send(ADMIN, "GET", "/admin/users", null).statusCode());
    }

    /**
     * A username is the same account however its capitals are typed, so "can't lock yourself
     * out" must hold for an administrator created as "Zed" and logged in as "zed".
     */
    @Test
    public void adminNamedWithCapitalsCannotLockThemselvesOutTest() throws Exception {
        final ObjectNode newAdmin = newUser("Zed", null).put("admin", true);
        assertEquals(201, send(ADMIN, "POST", "/admin/users", newAdmin).statusCode());

        final String zed = credentials("ZED", USER_PASSWORD);
        final JsonNode own = json(send(zed, "GET", "/admin/users/Zed", null));
        assertEquals("zed", own.path("username").asText());
        assertTrue(own.path("self").asBoolean());

        assertEquals(400, send(zed, "PUT", "/admin/users/Zed", general(null, true, false)).statusCode());
        assertEquals(400, send(zed, "PUT", "/admin/users/zed", general(null, false, true)).statusCode());
        assertEquals(400, send(zed, "DELETE", "/admin/users/ZED", null).statusCode());
        assertEquals(200, send(zed, "GET", "/admin/users", null).statusCode());

        // And there is one Zed, not two.
        assertEquals(400, send(ADMIN, "POST", "/admin/users", newUser("zed", null)).statusCode());
    }

    /**
     * Admin rights are re-checked on every request, so demoting an admin locks them out.
     */
    @Test
    public void demotedAdminIsLockedOutTest() throws Exception {
        final ObjectNode newAdmin = newUser("ivy", null).put("admin", true);
        assertEquals(201, send(ADMIN, "POST", "/admin/users", newAdmin).statusCode());

        final String ivy = credentials("ivy", USER_PASSWORD);
        assertEquals(200, send(ivy, "GET", "/admin/users", null).statusCode());

        assertEquals(200, send(ADMIN, "PUT", "/admin/users/ivy", general(null, true, false)).statusCode());
        assertEquals(401, send(ivy, "GET", "/admin/users", null).statusCode());
    }

    // Helpers

    private static JsonNode setting(
            final JsonNode configuration,
            final String key) {
        for (final JsonNode section : configuration.path("sections")) {
            for (final JsonNode setting : section.path("settings")) {
                final JsonNode settingKey = setting.path("key");
                if (key.equals(settingKey.asText())) {
                    return setting;
                }
            }
        }

        throw new AssertionError("No setting " + key + " in: " + configuration);
    }

    private static String label(
            final JsonNode rows,
            final String label) {
        for (final JsonNode row : rows) {
            final String rowLabel = row.path("label").asText();
            if (label.equals(rowLabel)) {
                return row.path("value").asText();
            }
        }

        throw new AssertionError("No row " + label + " in: " + rows);
    }

    private void createUser(
            final String username) throws Exception {
        final HttpResponse<String> created = send(ADMIN, "POST", "/admin/users", newUser(username, null));
        assertEquals(201, created.statusCode(), created.body());
    }

    private static JsonNode json(
            final HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        return MAPPER.readTree(response.body());
    }

    private static JsonNode find(
            final JsonNode users,
            final String username) {
        for (final JsonNode user : users) {
            final String name = user.path("username").asText();
            if (username.equals(name)) {
                return user;
            }
        }

        throw new AssertionError("No user " + username + " in: " + users);
    }

    private static boolean isDisconnected(
            final ImapConnection imap) {
        try {
            final List<String> lines = imap.command("n1", "NOOP");
            return !lines.getLast().startsWith("n1 OK");
        } catch (final IOException e) {
            return true;
        }
    }

}
