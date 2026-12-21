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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.typesafe.config.ConfigFactory;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;

import javax.annotation.Nullable;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Boots the whole stack exactly as {@link Application} does (Jetty, Curacao, and the JAMES
 * IMAP server) on ephemeral ports, using the given config resource, once per test class.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) // One server for all tests in a class.
public abstract class AbstractEndToEndTest {

    protected static final String PASSWORD = "secret";

    /**
     * The username and password of alice, an administrator, as {@link #send} takes them.
     */
    protected static final String ADMIN = credentials("alice", PASSWORD);

    protected static final String JSON = "application/json";
    protected static final String RFC822 = "message/rfc822";

    protected static final ObjectMapper MAPPER = new ObjectMapper();
    protected static final HttpClient HTTP = HttpClient.newHttpClient();

    private final String configResource_;

    private Server server_;

    protected String apiBaseUri_;
    protected int imapPort_;
    protected int imapsPort_;
    protected int smtpPort_;
    protected int smtpsPort_;

    protected AbstractEndToEndTest(
            final String configResource) {
        configResource_ = configResource;
    }

    @BeforeAll
    public final void startServer() throws Exception {
        // Curacao loads its config (and ours) through ConfigFactory.load() at context startup.
        System.setProperty("config.resource", configResource_);
        ConfigFactory.invalidateCaches();

        server_ = Application.buildServer("127.0.0.1", 0);
        server_.start();

        final int httpPort = ((ServerConnector) server_.getConnectors()[0]).getLocalPort();
        apiBaseUri_ = "http://127.0.0.1:" + httpPort + "/jasper/api/v1";

        // The IMAP and SMTP listeners were bound to port 0 too; ask the status API where they
        // ended up.
        final JsonNode status = getJson("/status");
        final JsonNode imap = status.path("imap");
        final JsonNode smtp = status.path("smtp");
        imapPort_ = firstPort(imap.path("listenAddresses"));
        imapsPort_ = firstPort(imap.path("imapsListenAddresses"));
        smtpPort_ = firstPort(smtp.path("listenAddresses"));
        smtpsPort_ = firstPort(smtp.path("smtpsListenAddresses"));
    }

    @AfterAll
    public final void stopServer() throws Exception {
        if (server_ != null) {
            server_.stop();
        }

        System.clearProperty("config.resource");
        ConfigFactory.invalidateCaches();
    }

    protected static String rfc822(
            final String subject) {
        return "From: test@example.com\r\n"
                + "To: alice@example.com\r\n"
                + "Subject: " + subject + "\r\n"
                + "Date: Thu, 09 Oct 2026 12:00:00 -0700\r\n"
                + "Message-ID: <" + System.nanoTime() + "@example.com>\r\n"
                + "\r\n"
                + "Hello, world.\r\n";
    }

    protected JsonNode appendMessage(
            final String username,
            final String mailbox,
            final String subject) throws Exception {
        final HttpResponse<String> response = post(
                "/users/" + username + "/mailboxes/" + mailbox + "/messages", RFC822, rfc822(subject));
        assertEquals(201, response.statusCode(), response.body());

        return MAPPER.readTree(response.body());
    }

    /**
     * How many messages are in one of a user's mailboxes, according to the HTTP API.
     */
    protected long countMessages(
            final String username,
            final String mailbox) throws Exception {
        for (final JsonNode m : getJson("/users/" + username + "/mailboxes").path("mailboxes")) {
            final String name = m.path("name").asText();
            if (mailbox.equals(name)) {
                return m.path("messages").asLong();
            }
        }

        throw new AssertionError("No mailbox: " + mailbox);
    }

    protected long totalMessages(
            final String user) throws Exception {
        long total = 0L;
        for (final JsonNode mailbox : getJson("/users/" + user + "/mailboxes").path("mailboxes")) {
            total += mailbox.path("messages").asLong();
        }

        return total;
    }

    /**
     * A username and password as {@link #send} takes them.
     */
    protected static String credentials(
            final String username,
            final String password) {
        return username + ":" + password;
    }

    /**
     * Sends an API request with {@code body} (if any) as JSON, and with the given
     * {@link #credentials} (if any) the way a browser sends them: HTTP Basic authentication.
     */
    protected HttpResponse<String> send(
            @Nullable final String credentials,
            final String method,
            final String path,
            @Nullable final JsonNode body) throws Exception {
        return send(credentials, method, path, JSON, (body == null) ? null : body.toString());
    }

    protected HttpResponse<String> send(
            @Nullable final String credentials,
            final String method,
            final String path,
            final String contentType,
            @Nullable final String body) throws Exception {
        final HttpRequest.Builder request = authorize(
                HttpRequest.newBuilder(URI.create(apiBaseUri_ + path)), credentials);
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request
                    .header("Content-Type", contentType)
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }

        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Limits how many messages a user may hold; null means unlimited.
     */
    protected void setMessageQuota(
            final String user,
            @Nullable final Long messages) throws Exception {
        final ObjectNode quota = MAPPER.createObjectNode().putNull("storageMegabytes").put("messages", messages);
        final HttpResponse<String> response = send(ADMIN, "PUT", "/admin/users/" + user + "/quota", quota);
        assertEquals(200, response.statusCode(), response.body());
    }

    /**
     * GETs a path relative to the application's root, e.g. {@code "/"} for the index page, with
     * the given {@link #credentials} (if any).
     */
    protected HttpResponse<String> getPage(
            @Nullable final String credentials,
            final String path) throws Exception {
        final String root = apiBaseUri_.substring(0, apiBaseUri_.length() - "/api/v1".length());
        final HttpRequest request = authorize(HttpRequest.newBuilder(URI.create(root + path)), credentials)
                .build();

        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> get(
            final String path) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(apiBaseUri_ + path))
                .build();

        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * POSTs JSON to the API.
     */
    protected HttpResponse<String> post(
            final String path,
            final String body) throws Exception {
        return post(path, JSON, body);
    }

    protected HttpResponse<String> post(
            final String path,
            final String contentType,
            final String body) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(apiBaseUri_ + path))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    protected JsonNode getJson(
            final String path) throws Exception {
        final HttpResponse<String> response = get(path);
        assertEquals(200, response.statusCode(), response.body());

        return MAPPER.readTree(response.body());
    }

    private static int firstPort(
            final JsonNode listenAddresses) {
        if (listenAddresses.isEmpty()) {
            return 0;
        }

        final String address = listenAddresses.get(0).asText();
        return Integer.parseInt(address.substring(address.lastIndexOf(':') + 1));
    }

    private static HttpRequest.Builder authorize(
            final HttpRequest.Builder request,
            @Nullable final String credentials) {
        if (credentials != null) {
            request.header("Authorization", "Basic "
                    + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
        }

        return request;
    }

}
