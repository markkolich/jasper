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
import com.kolich.buildversion.BuildVersion;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code POST /api/v1/messages}: messages described as JSON, composed into MIME by the server,
 * delivered to users' mailboxes, then read back over IMAP.
 */
public final class MessageDeliveryEndToEndTest extends AbstractEndToEndTest {

    private static final String BOB = "bob@example.com";

    public MessageDeliveryEndToEndTest() {
        super("jasper-test.conf");
    }

    @Test
    public void textMessageIsDeliveredToEveryTargetTest() throws Exception {
        // Two targets; the third names the same mailbox as the first, so it's delivered once.
        final HttpResponse<String> response = post("/messages", """
                {
                  "deliverTo": [
                    {"user": "alice"},
                    {"user": "bob@example.com", "mailbox": "Archive"},
                    {"user": "alice", "mailbox": "inbox"}
                  ],
                  "from": "Home Assistant <ha@home.lan>",
                  "to": ["Alice <alice@home.lan>", "bob@example.com"],
                  "subject": "Garage door is open",
                  "text": "The garage door has been open for 10 minutes.\\nClose it?",
                  "headers": {"X-Integration": "home-assistant"}
                }
                """);
        assertEquals(201, response.statusCode(), response.body());

        final JsonNode body = MAPPER.readTree(response.body());
        final JsonNode deliveries = body.path("deliveries");
        assertEquals(2, deliveries.size(), response.body());
        assertEquals("alice", deliveries.get(0).path("user").asText());
        assertEquals("INBOX", deliveries.get(0).path("mailbox").asText());
        assertEquals(BOB, deliveries.get(1).path("user").asText());
        assertEquals("Archive", deliveries.get(1).path("mailbox").asText());
        assertTrue(deliveries.get(1).path("delivered").asBoolean());

        final long uid = deliveries.get(1).path("uid").asLong();
        final String raw = fetchRaw(BOB, "Archive", uid);
        assertTrue(raw.contains("From: Home Assistant <ha@home.lan>"), raw);
        assertTrue(raw.contains("To: Alice <alice@home.lan>, bob@example.com"), raw);
        assertTrue(raw.contains("Subject: Garage door is open"), raw);
        assertTrue(raw.contains("X-Integration: home-assistant"), raw);
        // Which build wrote it, and which server and build delivered it, and when.
        final String build = "Jasper " + BuildVersion.getInstance().getVersion() + ", build "
                + BuildVersion.getInstance().getBuildNumber();
        assertTrue(raw.contains("X-Mailer: Jasper/" + BuildVersion.getInstance().getBuildNumber()
                + " (+https://github.com/markkolich/jasper)"), raw);
        assertTrue(raw.contains("X-Jasper-Delivered: by localhost (" + build + "); "), raw);
        assertTrue(raw.contains("Message-ID: " + body.path("messageId").asText()), raw);
        assertTrue(raw.contains("Content-Type: text/plain; charset=UTF-8"), raw);
        // Quoted-printable: a line-final "." is written as "=2E".
        assertTrue(raw.contains("The garage door has been open for 10 minutes"), raw);
        assertTrue(raw.contains("Close it?"), raw);

        // The JSON "\n" was stored as CRLF (RFC 5322): the body's IMAP literal is exactly this long.
        final String expectedBody = "The garage door has been open for 10 minutes=2E\r\nClose it?";
        final String bodyText = fetch(BOB, "Archive", uid, "(BODY.PEEK[TEXT])").getFirst();
        assertTrue(bodyText.endsWith("{" + expectedBody.length() + "}"), bodyText);
    }

    @Test
    public void htmlAndAttachmentsAreComposedIntoMimeTest() throws Exception {
        final HttpResponse<String> response = post("/messages", """
                {
                  "deliverTo": [{"user": "alice"}],
                  "from": "Zoë <zoe@example.com>",
                  "subject": "Résumé ☃",
                  "text": "Plain version",
                  "html": "<p>HTML version</p>",
                  "attachments": [
                    {"filename": "résumé.txt", "content": "%s"},
                    {"filename": "data.bin", "contentType": "application/x-custom", "content": "%s"}
                  ]
                }
                """.formatted(base64("Hello, attachment."), base64("\u0000\u0001\u0002")));
        assertEquals(201, response.statusCode(), response.body());
        final long uid = MAPPER.readTree(response.body()).path("deliveries").get(0).path("uid").asLong();

        final String raw = fetchRaw("alice", "INBOX", uid);
        // RFC 2047 encoded (mime4j picks Q or B, whichever is shorter).
        assertTrue(raw.contains("Subject: =?UTF-8?"), raw);
        assertTrue(raw.contains("Content-Disposition: attachment; filename=data.bin"), raw);
        // RFC 2047 encoded (mime4j picks the smallest charset that fits: ISO-8859-1 here).
        assertTrue(raw.contains("filename=\"=?ISO-8859-1?Q?r=E9sum=E9=2Etxt?=\""), raw);
        assertTrue(raw.contains(base64("Hello, attachment.")), raw);

        // JAMES parsed it into the structure a client sees: mixed(alternative(plain, html), 2 files).
        final String structure = String.join("\n", fetch("alice", "INBOX", uid, "(BODYSTRUCTURE)"));
        assertTrue(structure.contains("\"MIXED\""), structure);
        assertTrue(structure.contains("\"ALTERNATIVE\""), structure);
        assertTrue(structure.contains("\"TEXT\" \"HTML\""), structure);
        assertTrue(structure.contains("\"APPLICATION\" \"X-CUSTOM\""), structure);
        assertTrue(structure.contains("(\"filename\" \"data.bin\")"), structure);
    }

    @Test
    public void flagsAreSetOnDeliveryTest() throws Exception {
        final HttpResponse<String> response = post("/messages", """
                {
                  "deliverTo": [{"user": "alice", "mailbox": "Sent"}],
                  "from": "alice@home.lan",
                  "subject": "Already read",
                  "flags": ["\\\\Seen", "\\\\Flagged", "$Important"]
                }
                """);
        assertEquals(201, response.statusCode(), response.body());
        final long uid = MAPPER.readTree(response.body()).path("deliveries").get(0).path("uid").asLong();

        final String flags = String.join("\n", fetch("alice", "Sent", uid, "(FLAGS)"));
        assertTrue(flags.contains("\\Seen"), flags);
        assertTrue(flags.contains("\\Flagged"), flags);
        assertTrue(flags.contains("$Important"), flags);
    }

    @Test
    public void unknownUserOrMailboxFailsTheWholeRequestTest() throws Exception {
        final long before = inboxMessages(BOB);

        final HttpResponse<String> unknownUser = deliver(Map.of(
                "deliverTo", List.of(Map.of("user", BOB), Map.of("user", "nobody")),
                "from", "test@example.com"));
        assertEquals(404, unknownUser.statusCode(), unknownUser.body());
        assertTrue(unknownUser.body().contains("Found no user: nobody"), unknownUser.body());

        final HttpResponse<String> unknownMailbox = deliver(Map.of(
                "deliverTo", List.of(Map.of("user", BOB), Map.of("user", BOB, "mailbox", "Nope")),
                "from", "test@example.com"));
        assertEquals(404, unknownMailbox.statusCode(), unknownMailbox.body());
        assertTrue(unknownMailbox.body().contains("Found no mailbox 'Nope'"), unknownMailbox.body());

        // Nothing was delivered to the valid target either.
        assertEquals(before, inboxMessages(BOB));
    }

    @Test
    public void invalidRequestsAreRejectedTest() throws Exception {
        final List<Object> alice = List.of(Map.of("user", "alice"));
        final String from = "a@example.com";
        final List<Object> badBase64 = List.of(Map.of("filename", "a.txt", "content", "%%%"));
        final List<Object> badContentType = List.of(Map.of("filename", "a.txt", "contentType", "text",
                "content", base64("a")));
        final Map<String, Map<String, Object>> invalid = Map.of(
                "'deliverTo' must list", Map.of("from", from),
                "'from' is required", Map.of("deliverTo", alice),
                "Invalid 'from' address", Map.of("deliverTo", alice, "from", "not an <address"),
                "must not contain line breaks", Map.of("deliverTo", alice, "from", from,
                "subject", "Hi\r\nBcc: everyone@example.com"),
                "can't be set through 'headers'", Map.of("deliverTo", alice, "from", from,
                "headers", Map.of("Content-Type", "text/evil")),
                "not valid base64", Map.of("deliverTo", alice, "from", from, "attachments", badBase64),
                "invalid 'contentType'", Map.of("deliverTo", alice, "from", from, "attachments", badContentType),
                "Invalid flag", Map.of("deliverTo", alice, "from", from, "flags", List.of("\\Recent")));
        for (final Map.Entry<String, Map<String, Object>> request : invalid.entrySet()) {
            final HttpResponse<String> response = deliver(request.getValue());
            assertEquals(400, response.statusCode(), response.body());
            assertTrue(response.body().contains(request.getKey()), response.body());
        }

        final HttpResponse<String> malformed = post("/messages", "{\"deliverTo\": ");
        assertEquals(400, malformed.statusCode(), malformed.body());
        assertTrue(malformed.body().contains("Failed to parse request JSON"), malformed.body());
    }

    /**
     * A page on another web site can post here only as a form or as plain text, so neither is
     * read: JSON must say it is JSON, and a raw message that it is a message.
     */
    @Test
    public void postsMustDeclareWhatTheyAreTest() throws Exception {
        final long before = inboxMessages(BOB);
        final String json = MAPPER.writeValueAsString(Map.of(
                "deliverTo", List.of(Map.of("user", BOB)),
                "from", "test@example.com"));

        for (final String contentType : List.of("text/plain", "application/x-www-form-urlencoded",
                "multipart/form-data; boundary=x")) {
            assertEquals(415, post("/messages", contentType, json).statusCode(), contentType);
            assertEquals(415, post("/users/" + BOB + "/mailboxes/INBOX/messages", contentType, rfc822("Forged"))
                    .statusCode(), contentType);
        }

        assertEquals(415, post("/users/" + BOB + "/mailboxes/INBOX/messages", JSON, rfc822("Not JSON")).statusCode());

        assertEquals(before, inboxMessages(BOB));
        assertEquals(201, post("/messages", "application/json; charset=utf-8", json).statusCode());
    }

    /**
     * A message saved with Unix line endings is stored with CRLF ones, which is what IMAP
     * clients expect: "Hello.\nSecond line.\n" is 20 bytes as posted, 22 as stored.
     */
    @Test
    public void rawMessageWithBareLineFeedsIsStoredWithCrlfTest() throws Exception {
        final String message = "From: test@example.com\nTo: " + BOB + "\nSubject: Unix line endings\n\n"
                + "Hello.\nSecond line.\n";
        final HttpResponse<String> response = post("/users/" + BOB + "/mailboxes/INBOX/messages", RFC822,
                message);
        assertEquals(201, response.statusCode(), response.body());

        final long uid = MAPPER.readTree(response.body()).path("uid").asLong();
        final List<String> lines = fetch(BOB, "INBOX", uid, "(BODY.PEEK[TEXT])");
        assertTrue(lines.getFirst().endsWith("BODY[TEXT] {22}"), lines::toString);
    }

    /**
     * A full quota is only discovered while delivering, so it's reported per delivery:
     * 207 Multi-Status when some deliveries succeeded, 507 when none did.
     */
    @Test
    public void overQuotaIsReportedPerDeliveryTest() throws Exception {
        setMessageQuota(BOB, totalMessages(BOB));
        try {
            final HttpResponse<String> partial = deliver(Map.of(
                    "deliverTo", List.of(Map.of("user", "alice"), Map.of("user", BOB)),
                    "from", "test@example.com"));
            assertEquals(207, partial.statusCode(), partial.body());
            final JsonNode deliveries = MAPPER.readTree(partial.body()).path("deliveries");
            assertTrue(deliveries.get(0).path("delivered").asBoolean());
            assertFalse(deliveries.get(1).path("delivered").asBoolean());
            assertTrue(deliveries.get(1).path("error").asText().contains("over quota"), partial.body());

            final HttpResponse<String> none = deliver(Map.of(
                    "deliverTo", List.of(Map.of("user", BOB)),
                    "from", "test@example.com"));
            assertEquals(507, none.statusCode(), none.body());
        } finally {
            setMessageQuota(BOB, null);
        }
    }

    private HttpResponse<String> deliver(
            final Map<String, ?> request) throws Exception {
        return post("/messages", MAPPER.writeValueAsString(request));
    }

    private long inboxMessages(
            final String user) throws Exception {
        return countMessages(user, "INBOX");
    }

    private String fetchRaw(
            final String user,
            final String mailbox,
            final long uid) throws Exception {
        return String.join("\n", fetch(user, mailbox, uid, "(BODY.PEEK[])"));
    }

    private List<String> fetch(
            final String user,
            final String mailbox,
            final long uid,
            final String items) throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.ok("a1", "LOGIN \"" + user + "\" " + PASSWORD);
            imap.ok("a2", "SELECT " + mailbox);
            return imap.ok("a3", "UID FETCH " + uid + " " + items);
        }
    }

    private static String base64(
            final String content) {
        return Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    }

}
