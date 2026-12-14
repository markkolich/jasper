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
import org.apache.commons.net.smtp.AuthenticatingSMTPClient;
import org.apache.commons.net.smtp.AuthenticatingSMTPClient.AUTH_METHOD;
import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;
import java.net.http.HttpResponse;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server with TLS enabled, and therefore (by default) {@code require-ssl = true}.
 * Subclasses supply the config (keystore vs. PEM files) and the certificate the server uses.
 *
 * <p>The test client trusts exactly that certificate and verifies the hostname, the same way
 * a mail client that has been told to trust a self-signed certificate would.
 */
public abstract class AbstractTlsEndToEndTest extends AbstractEndToEndTest {

    private static final int SOCKET_TIMEOUT_MS = 10_000;

    private static final String SMTP_CLIENT_NAME = "client.example.com";

    private SSLContext sslContext_;

    protected AbstractTlsEndToEndTest(
            final String configResource) {
        super(configResource);
    }

    /**
     * The certificate the server presents.
     */
    protected abstract X509Certificate getServerCertificate() throws Exception;

    @Test
    public void statusReportsTlsTest() throws Exception {
        final JsonNode imap = getJson("/status").path("imap");

        assertTrue(imap.path("startTls").asBoolean());
        assertTrue(imap.path("requireSsl").asBoolean());
        assertTrue(imapsPort_ > 0);
    }

    /**
     * Before STARTTLS the server advertises STARTTLS and LOGINDISABLED (RFC 3501 6.2.3), and
     * refuses a cleartext password.
     */
    @Test
    public void cleartextLoginIsRefusedBeforeStartTlsTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            final String capabilities = String.join("\n", imap.ok("a1", "CAPABILITY"));
            assertTrue(capabilities.contains("STARTTLS"), capabilities);
            assertTrue(capabilities.contains("LOGINDISABLED"), capabilities);

            final List<String> login = imap.command("a2", "LOGIN alice " + PASSWORD);
            assertTrue(login.getLast().startsWith("a2 NO"), login::toString);
        }
    }

    @Test
    public void startTlsUpgradesConnectionThenLoginSucceedsTest() throws Exception {
        try (ImapConnection imap = ImapConnection.plain(imapPort_)) {
            imap.startTls(getSslContext());
            assertTrue(imap.isEncrypted());

            final String capabilities = String.join("\n", imap.ok("a1", "CAPABILITY"));
            assertFalse(capabilities.contains("LOGINDISABLED"), capabilities);
            assertFalse(capabilities.contains("STARTTLS"), capabilities);

            imap.ok("a2", "LOGIN alice " + PASSWORD);
            imap.ok("a3", "SELECT INBOX");
            imap.ok("a4", "LOGOUT");
        }
    }

    @Test
    public void implicitTlsLoginSucceedsTest() throws Exception {
        try (ImapConnection imap = ImapConnection.implicitTls(imapsPort_, getSslContext())) {
            assertTrue(imap.getGreeting().startsWith("* OK"), imap.getGreeting());

            imap.ok("a1", "LOGIN alice " + PASSWORD);
            imap.ok("a2", "SELECT INBOX");
            imap.ok("a3", "LOGOUT");
        }
    }

    @Test
    public void untrustedClientRefusesHandshakeTest() throws Exception {
        // A client trusting only the JDK's public CAs must reject the self-signed certificate.
        final SSLContext defaultContext = SSLContext.getDefault();
        assertThrows(SSLHandshakeException.class, () -> ImapConnection.implicitTls(imapsPort_, defaultContext));
    }

    @Test
    public void certificatesCanBeReloadedTest() throws Exception {
        assertEquals(200, post("/tls/reload", "").statusCode());

        try (ImapConnection imap = ImapConnection.implicitTls(imapsPort_, getSslContext())) {
            imap.ok("a1", "LOGIN bob@example.com " + PASSWORD);
            imap.ok("a2", "LOGOUT");
        }

        final AuthenticatingSMTPClient smtp = smtpConnect(smtpsPort_, true);
        try {
            assertTrue(smtp.auth(AUTH_METHOD.PLAIN, "bob@example.com", PASSWORD), smtp.getReplyString());
        } finally {
            smtp.disconnect();
        }
    }

    /**
     * With TLS the profile points Apple Mail at the implicit TLS listeners, says to use TLS, and
     * brings the server's self-signed certificate with it.
     */
    @Test
    public void mailProfileUsesTheImplicitTlsListenersAndCarriesTheCertificateTest() throws Exception {
        final HttpResponse<String> response = get("/users/alice/mobileconfig");
        assertEquals(200, response.statusCode(), response.body());

        final Map<String, String> account = MailProfiles.accountPayload(response.body());
        assertEquals(String.valueOf(imapsPort_), account.get("IncomingMailServerPortNumber"));
        assertEquals("true", account.get("IncomingMailServerUseSSL"));
        assertEquals(String.valueOf(smtpsPort_), account.get("OutgoingMailServerPortNumber"));
        assertEquals("true", account.get("OutgoingMailServerUseSSL"));

        assertArrayEquals(getServerCertificate().getEncoded(),
                MailProfiles.certificate(response.body()).orElseThrow());
    }

    // SMTP submission

    @Test
    public void statusReportsSmtpTlsTest() throws Exception {
        assertTrue(getJson("/status").path("smtp").path("startTls").asBoolean());
        assertTrue(smtpPort_ > 0);
        assertTrue(smtpsPort_ > 0);
    }

    /**
     * Before STARTTLS the server offers STARTTLS but not AUTH, and refuses a cleartext password
     * from a client that sends one anyway.
     */
    @Test
    public void smtpPasswordIsRefusedBeforeStartTlsTest() throws Exception {
        final AuthenticatingSMTPClient smtp = smtpConnect(smtpPort_, false);
        try {
            assertTrue(smtp.getReplyString().contains("STARTTLS"), smtp.getReplyString());
            assertFalse(smtp.getReplyString().contains("AUTH"), smtp.getReplyString());

            // Whether the password comes with the command, or after the server prompts for it.
            assertFalse(smtp.auth(AUTH_METHOD.PLAIN, "alice", PASSWORD));
            assertEquals(530, smtp.getReplyCode(), smtp.getReplyString());
            assertFalse(smtp.auth(AUTH_METHOD.LOGIN, "alice", PASSWORD));
            assertEquals(530, smtp.getReplyCode(), smtp.getReplyString());
            assertFalse(smtp.setSender("alice@localhost"));
        } finally {
            smtp.disconnect();
        }
    }

    @Test
    public void smtpStartTlsUpgradesConnectionThenMailIsDeliveredTest() throws Exception {
        final long before = countMessages("bob@example.com", "INBOX");

        final AuthenticatingSMTPClient smtp = smtpConnect(smtpPort_, false);
        try {
            assertTrue(smtp.execTLS(), smtp.getReplyString());

            // Capabilities are asked for again once encrypted: now AUTH, and no more STARTTLS.
            assertTrue(smtp.elogin(SMTP_CLIENT_NAME), smtp.getReplyString());
            assertTrue(smtp.getReplyString().contains("AUTH"), smtp.getReplyString());
            assertFalse(smtp.getReplyString().contains("STARTTLS"), smtp.getReplyString());

            assertTrue(smtp.auth(AUTH_METHOD.PLAIN, "alice", PASSWORD), smtp.getReplyString());
            assertTrue(smtp.sendSimpleMessage("alice@localhost", "bob@example.com", rfc822("Over STARTTLS")),
                    smtp.getReplyString());
        } finally {
            smtp.disconnect();
        }

        assertEquals(before + 1, countMessages("bob@example.com", "INBOX"));
    }

    @Test
    public void smtpImplicitTlsMailIsDeliveredTest() throws Exception {
        final long before = countMessages("alice", "INBOX");

        final AuthenticatingSMTPClient smtp = smtpConnect(smtpsPort_, true);
        try {
            assertTrue(smtp.auth(AUTH_METHOD.LOGIN, "bob@example.com", PASSWORD), smtp.getReplyString());
            assertTrue(smtp.sendSimpleMessage("bob@example.com", "alice@localhost", rfc822("Over implicit TLS")),
                    smtp.getReplyString());
        } finally {
            smtp.disconnect();
        }

        assertEquals(before + 1, countMessages("alice", "INBOX"));
    }

    // Helpers

    private SSLContext getSslContext() throws Exception {
        if (sslContext_ == null) {
            final KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
            trustStore.load(null, null);
            trustStore.setCertificateEntry("jasper", getServerCertificate());

            final TrustManagerFactory tmf = TrustManagerFactory.getInstance(
                    TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);

            sslContext_ = SSLContext.getInstance("TLS");
            sslContext_.init(null, tmf.getTrustManagers(), null);
        }

        return sslContext_;
    }

    /**
     * Connects and says EHLO, verifying the server's certificate and hostname whenever TLS
     * starts: straight away when {@code implicitTls}, otherwise on {@code execTLS()}.
     */
    private AuthenticatingSMTPClient smtpConnect(
            final int port,
            final boolean implicitTls) throws Exception {
        final AuthenticatingSMTPClient smtp = new AuthenticatingSMTPClient(implicitTls, getSslContext());
        smtp.setEndpointCheckingEnabled(true);
        smtp.setDefaultTimeout(SOCKET_TIMEOUT_MS);
        smtp.connect("127.0.0.1", port);
        assertTrue(smtp.elogin(SMTP_CLIENT_NAME), smtp.getReplyString());

        return smtp;
    }

}
