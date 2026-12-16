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
import com.kolich.buildversion.BuildVersion;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient.AUTH_METHOD;
import org.apache.commons.net.smtp.SMTPConnectionClosedException;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.io.IOException;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mail submission over SMTP with TLS disabled, using a real SMTP client library: who may send,
 * and where a message ends up (a Jasper user's INBOX, or nowhere).
 */
public final class SmtpSubmissionEndToEndTest extends AbstractEndToEndTest {

    private static final int SOCKET_TIMEOUT_MS = 10_000;

    private static final String ALICE = "alice";
    private static final String BOB = "bob@example.com";

    private static final String INBOX = "INBOX";

    private static final int AUTHENTICATION_REQUIRED = 530;
    private static final int AUTHENTICATION_FAILED = 535;
    private static final int MAILBOX_FULL = 552;
    private static final int LOGIN_NO_LONGER_VALID = 421;

    /**
     * As in {@code SubmissionAuthHook} and {@code MailDelivery}.
     */
    private static final int MAX_FAILED_LOGINS = 3;
    private static final long MAX_MESSAGE_SIZE_BYTES = 25L * 1024L * 1024L;

    /**
     * Users made by these tests get a doubled PASSWORD, which satisfies the 8 character minimum.
     */
    private static final String USER_PASSWORD = PASSWORD + PASSWORD;

    public SmtpSubmissionEndToEndTest() {
        super("jasper-test.conf");
    }

    @Test
    public void statusReportsSmtpListenerTest() throws Exception {
        final JsonNode smtp = getJson("/status").path("smtp");

        assertTrue(smtpPort_ > 0);
        assertFalse(smtp.path("startTls").asBoolean());
        // No implicit TLS listener without TLS, even though smtps-bind has a default.
        assertTrue(smtp.path("smtpsListenAddresses").isEmpty());
    }

    @Test
    public void mailIsRefusedWithoutLoginTest() throws Exception {
        final AuthenticatingSMTPClient client = connect();
        try {
            assertFalse(client.setSender("alice@localhost"));
            assertEquals(AUTHENTICATION_REQUIRED, client.getReplyCode(), client.getReplyString());
        } finally {
            client.disconnect();
        }
    }

    @Test
    public void wrongPasswordIsRejectedTest() throws Exception {
        final AuthenticatingSMTPClient client = connect();
        try {
            assertFalse(client.auth(AUTH_METHOD.PLAIN, ALICE, "not-the-password"));
            assertEquals(AUTHENTICATION_FAILED, client.getReplyCode(), client.getReplyString());

            // Still not logged in.
            assertFalse(client.setSender("alice@localhost"));
            assertEquals(AUTHENTICATION_REQUIRED, client.getReplyCode(), client.getReplyString());
        } finally {
            client.disconnect();
        }
    }

    /**
     * A user is addressed by their whole username when it is an address, or by their username
     * at a local domain; either way the message lands in their INBOX, as received by the server.
     */
    @Test
    public void mailToUsersIsDeliveredToTheirInboxesTest() throws Exception {
        final String subject = "Hello over SMTP " + System.nanoTime();
        final long aliceBefore = countMessages(ALICE, INBOX);
        final long bobBefore = countMessages(BOB, INBOX);

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            assertTrue(client.sendSimpleMessage("alice@localhost",
                    new String[]{"Alice@LOCALHOST", BOB, "stranger@example.org"}, rfc822(subject)),
                    client.getReplyString());
            assertTrue(client.logout());
        } finally {
            client.disconnect();
        }

        assertEquals(aliceBefore + 1, countMessages(ALICE, INBOX));
        assertEquals(bobBefore + 1, countMessages(BOB, INBOX));

        final String delivered = fetchBySubject(BOB, subject);
        assertTrue(delivered.contains("Subject: " + subject), delivered);
        assertTrue(delivered.contains("Hello, world."), delivered);
        assertTrue(delivered.contains("Received: from "), delivered);
        // The Received header, and Jasper's own trace header, name this build.
        final String build = "Jasper " + BuildVersion.getInstance().getVersion() + ", build "
                + BuildVersion.getInstance().getBuildNumber();
        assertTrue(delivered.contains("by localhost (" + build + ") with ESMTPA"), delivered);
        assertTrue(delivered.contains("X-Jasper-Delivered: by localhost (" + build + "); "), delivered);
    }

    /**
     * A recipient with no domain is read as {@code @localhost}, a local domain by default.
     */
    @Test
    public void recipientWithoutDomainIsLocalTest() throws Exception {
        final long before = countMessages(ALICE, INBOX);

        final AuthenticatingSMTPClient client = login(BOB);
        try {
            assertTrue(client.sendSimpleMessage("cron@localhost", ALICE, rfc822("Nightly backup finished")),
                    client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(before + 1, countMessages(ALICE, INBOX));
    }

    /**
     * Mail for anyone who isn't a Jasper user is accepted, so the client believes it was sent,
     * and dropped. That includes a username at a domain that isn't local.
     */
    @Test
    public void mailToOtherAddressesIsAcceptedAndDiscardedTest() throws Exception {
        final long aliceBefore = totalMessages(ALICE);
        final long bobBefore = totalMessages(BOB);

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            assertTrue(client.sendSimpleMessage("alice@localhost",
                    new String[]{"stranger@example.org", "alice@example.org", "bob@localhost"},
                    rfc822("Into the void")), client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(aliceBefore, totalMessages(ALICE));
        assertEquals(bobBefore, totalMessages(BOB));
    }

    /**
     * Mail to {@code jasper} at a local domain goes to Jasper's own agent, which has no mailbox:
     * it answers with a hello in the INBOX of the user who logged in to send it, threaded under
     * the original, and delivers the message itself nowhere.
     */
    @Test
    public void jasperRepliesToTheSenderTest() throws Exception {
        final String subject = "Hello Jasper " + System.nanoTime();
        final String messageId = "<" + System.nanoTime() + "@localhost>";
        final long aliceBefore = totalMessages(ALICE);
        final long bobBefore = totalMessages(BOB);

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            assertTrue(client.sendSimpleMessage("alice@localhost", "Jasper@LOCALHOST",
                    message("Alice <alice@localhost>", "jasper@localhost", subject, messageId)),
                    client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(aliceBefore + 1, totalMessages(ALICE));
        assertEquals(bobBefore, totalMessages(BOB));
        final String reply = fetchBySubject(ALICE, "Re: " + subject);
        assertTrue(reply.contains("From: Jasper <jasper@localhost>"), reply);
        assertTrue(reply.contains("To: alice@localhost"), reply);
        assertTrue(reply.contains("Subject: Re: " + subject), reply);
        assertTrue(reply.contains("In-Reply-To: " + messageId), reply);
        assertTrue(reply.contains("References: " + messageId), reply);
        assertTrue(reply.contains("Auto-Submitted: auto-replied"), reply);
        assertTrue(reply.contains("Hello from Jasper!"), reply);
    }

    /**
     * The reply goes to whoever logged in, never to the {@code From} the client wrote, which can
     * be anyone. A user whose username is an address is written to at that address.
     */
    @Test
    public void jasperRepliesToTheLoginNotTheFromAddressTest() throws Exception {
        final String subject = "Pretending to be Alice " + System.nanoTime();
        final long aliceBefore = totalMessages(ALICE);
        final long bobBefore = totalMessages(BOB);

        final AuthenticatingSMTPClient client = login(BOB);
        try {
            assertTrue(client.sendSimpleMessage("alice@localhost", "jasper@localhost",
                    message("alice@localhost", "jasper@localhost", subject, null)), client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(aliceBefore, totalMessages(ALICE));
        assertEquals(bobBefore + 1, totalMessages(BOB));
        assertTrue(fetchBySubject(BOB, "Re: " + subject).contains("To: " + BOB));
    }

    /**
     * A message sent automatically (RFC 3834) is left unanswered, or two auto-responders could
     * answer each other for ever; and {@code jasper} at a domain that isn't local is nobody.
     */
    @Test
    public void jasperLeavesAutomaticMailUnansweredTest() throws Exception {
        final long aliceBefore = totalMessages(ALICE);

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            final String outOfOffice = message("alice@localhost", "jasper@localhost", "Out of office", null);
            assertTrue(client.sendSimpleMessage("alice@localhost", "jasper@localhost",
                    "Auto-Submitted: auto-replied\r\n" + outOfOffice), client.getReplyString());
            assertTrue(client.sendSimpleMessage("alice@localhost", "jasper@example.org",
                    message("alice@localhost", "jasper@example.org", "Elsewhere", null)), client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(aliceBefore, totalMessages(ALICE));
    }

    /**
     * SMTP has one reply per message, not per recipient: a full mailbox is only an error when
     * the message reached nobody.
     */
    @Test
    public void fullMailboxIsReportedWhenNobodyGotTheMessageTest() throws Exception {
        setMessageQuota(BOB, totalMessages(BOB));
        try {
            final long aliceBefore = countMessages(ALICE, INBOX);
            final long bobBefore = countMessages(BOB, INBOX);

            final AuthenticatingSMTPClient client = login(ALICE);
            try {
                assertFalse(client.sendSimpleMessage("alice@localhost", BOB, rfc822("No room")));
                assertEquals(MAILBOX_FULL, client.getReplyCode(), client.getReplyString());

                assertTrue(client.sendSimpleMessage("alice@localhost", new String[]{BOB, "alice@localhost"},
                        rfc822("Room for one")), client.getReplyString());
            } finally {
                client.disconnect();
            }

            assertEquals(aliceBefore + 1, countMessages(ALICE, INBOX));
            assertEquals(bobBefore, countMessages(BOB, INBOX));
        } finally {
            setMessageQuota(BOB, null);
        }
    }

    /**
     * The size limit applies to what is actually sent, whatever the client declared up front.
     */
    @Test
    public void oversizedMessageIsRefusedAndNotDeliveredTest() throws Exception {
        final long before = countMessages(ALICE, INBOX);
        final String line = "x".repeat(998) + "\r\n";
        final String tooBig = rfc822("Too big") + line.repeat((int) (MAX_MESSAGE_SIZE_BYTES / line.length()) + 1);

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            assertFalse(client.sendSimpleMessage("alice@localhost", "alice@localhost", tooBig));
            assertEquals(MAILBOX_FULL, client.getReplyCode(), client.getReplyString());
            assertTrue(client.getReplyString().contains("5.3.4"), client.getReplyString());

            // The connection is still good for a message that fits.
            assertTrue(client.sendSimpleMessage("alice@localhost", "alice@localhost", rfc822("Fits")),
                    client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertEquals(before + 1, countMessages(ALICE, INBOX));
    }

    /**
     * One connection may carry several messages, and a line that starts with a dot arrives as
     * it was written (SMTP doubles the dot on the wire, as "." alone ends the message).
     */
    @Test
    public void severalMessagesOnOneConnectionArriveIntactTest() throws Exception {
        final String first = "First of two " + System.nanoTime();
        final String second = "Second of two " + System.nanoTime();

        final AuthenticatingSMTPClient client = login(ALICE);
        try {
            assertTrue(client.sendSimpleMessage("alice@localhost", BOB, rfc822(first)), client.getReplyString());
            assertTrue(client.sendSimpleMessage("alice@localhost", BOB,
                    rfc822(second) + ".a line starting with a dot\r\n..and one with two\r\n"), client.getReplyString());
        } finally {
            client.disconnect();
        }

        assertTrue(fetchBySubject(BOB, first).contains("Hello, world."));
        final String delivered = fetchBySubject(BOB, second);
        assertTrue(delivered.contains("\n.a line starting with a dot\n..and one with two"), delivered);
    }

    @Test
    public void disabledUserCannotLogInTest() throws Exception {
        createUser("dora");
        setEnabled("dora", false);

        final AuthenticatingSMTPClient client = connect();
        try {
            assertFalse(client.auth(AUTH_METHOD.PLAIN, "dora", USER_PASSWORD));
            assertEquals(AUTHENTICATION_FAILED, client.getReplyCode(), client.getReplyString());
        } finally {
            client.disconnect();
        }
    }

    /**
     * A login doesn't outlive what it was made with: once the account is disabled or deleted,
     * the next message on a connection that logged in earlier is refused and the connection
     * closed.
     */
    @Test
    public void openConnectionsEndWhenTheAccountChangesTest() throws Exception {
        final long before = countMessages(ALICE, INBOX);

        createUser("sam");
        final AuthenticatingSMTPClient disabled = login("sam", USER_PASSWORD);
        try {
            assertTrue(disabled.sendSimpleMessage("sam@localhost", ALICE, rfc822("While enabled")),
                    disabled.getReplyString());
            setEnabled("sam", false);
            assertRefusedAndClosed(disabled);
        } finally {
            disabled.disconnect();
        }

        createUser("uma");
        final AuthenticatingSMTPClient deleted = login("uma", USER_PASSWORD);
        try {
            assertEquals(200, send(ADMIN, "DELETE", "/admin/users/uma", null).statusCode());
            assertRefusedAndClosed(deleted);
        } finally {
            deleted.disconnect();
        }

        assertEquals(before + 1, countMessages(ALICE, INBOX));
    }

    /**
     * Guessing passwords costs a new connection every few tries.
     */
    @Test
    public void connectionIsClosedAfterRepeatedFailedLoginsTest() throws Exception {
        final AuthenticatingSMTPClient client = connect();
        try {
            for (int attempt = 1; attempt <= MAX_FAILED_LOGINS; attempt++) {
                assertFalse(client.auth(AUTH_METHOD.PLAIN, ALICE, "wrong-" + attempt));
                assertEquals(AUTHENTICATION_FAILED, client.getReplyCode(), client.getReplyString());
            }

            assertThrows(IOException.class, () -> client.auth(AUTH_METHOD.PLAIN, ALICE, PASSWORD));
        } finally {
            client.disconnect();
        }

        // Only that connection: the account itself isn't locked.
        login(ALICE).disconnect();
    }

    /**
     * The next message is refused with 421, the reply that says the server is hanging up, which
     * the client library reports as the connection having been closed.
     */
    private static void assertRefusedAndClosed(
            final AuthenticatingSMTPClient client) {
        final SMTPConnectionClosedException closed = assertThrows(SMTPConnectionClosedException.class,
                () -> client.setSender("anyone@localhost"));
        assertTrue(closed.getMessage().contains(String.valueOf(LOGIN_NO_LONGER_VALID)), closed.getMessage());
    }

    private void createUser(
            final String username) throws Exception {
        final ObjectNode user = MAPPER.createObjectNode().put("username", username).put("password", USER_PASSWORD);
        final HttpResponse<String> created = send(ADMIN, "POST", "/admin/users", user);
        assertEquals(201, created.statusCode(), created.body());
    }

    private void setEnabled(
            final String username,
            final boolean enabled) throws Exception {
        final ObjectNode update = MAPPER.createObjectNode().put("enabled", enabled).put("admin", false);
        final HttpResponse<String> updated = send(ADMIN, "PUT", "/admin/users/" + username, update);
        assertEquals(200, updated.statusCode(), updated.body());
    }

    private AuthenticatingSMTPClient connect() throws Exception {
        final AuthenticatingSMTPClient client = new AuthenticatingSMTPClient();
        client.setDefaultTimeout(SOCKET_TIMEOUT_MS);
        client.connect("127.0.0.1", smtpPort_);
        assertTrue(client.elogin("client.example.com"), client.getReplyString());

        return client;
    }

    private AuthenticatingSMTPClient login(
            final String username) throws Exception {
        return login(username, PASSWORD);
    }

    private AuthenticatingSMTPClient login(
            final String username,
            final String password) throws Exception {
        final AuthenticatingSMTPClient client = connect();
        assertTrue(client.auth(AUTH_METHOD.PLAIN, username, password), client.getReplyString());

        return client;
    }

    private static String message(
            final String from,
            final String to,
            final String subject,
            @Nullable final String messageId) {
        return "From: " + from + "\r\n"
                + "To: " + to + "\r\n"
                + "Subject: " + subject + "\r\n"
                + "Date: Thu, 09 Oct 2026 12:00:00 -0700\r\n"
                + ((messageId == null) ? "" : "Message-ID: " + messageId + "\r\n")
                + "\r\n"
                + "Hello, Jasper.\r\n";
    }

    /**
     * The raw message in the user's INBOX with the given (unique) subject, read over IMAP.
     */
    private String fetchBySubject(
            final String user,
            final String subject) throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN \"" + user + "\" " + PASSWORD);
            imap.ok("a2", "SELECT INBOX");
            final String uid = imap.ok("a3", "UID SEARCH SUBJECT \"" + subject + "\"").stream()
                    .filter(line -> line.startsWith("* SEARCH "))
                    .map(line -> line.substring("* SEARCH ".length()).trim())
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No message with subject: " + subject));
            return String.join("\n", imap.ok("a4", "UID FETCH " + uid + " (BODY.PEEK[])"));
        }
    }

}
