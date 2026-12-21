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

package jasper.components.profile;

import jasper.MailProfiles;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class MobileConfigTest {

    @Test
    public void describesTheAccountTest() throws Exception {
        final String xml = profile("mark", "Mark").toXml();
        final Map<String, String> account = MailProfiles.accountPayload(xml);

        assertEquals("com.apple.mail.managed", account.get("PayloadType"));
        assertEquals("EmailTypeIMAP", account.get("EmailAccountType"));
        assertEquals("Mark", account.get("EmailAccountName"));
        assertEquals("mark@example.com", account.get("EmailAddress"));
        assertEquals("mark@example.com", account.get("EmailAccountDescription"));
        assertEquals("mail.example.com", account.get("IncomingMailServerHostName"));
        assertEquals("1993", account.get("IncomingMailServerPortNumber"));
        assertEquals("true", account.get("IncomingMailServerUseSSL"));
        assertEquals("mark", account.get("IncomingMailServerUsername"));
        assertEquals("mail.example.com", account.get("OutgoingMailServerHostName"));
        assertEquals("1465", account.get("OutgoingMailServerPortNumber"));
        assertEquals("true", account.get("OutgoingMailServerUseSSL"));
        assertEquals("mark", account.get("OutgoingMailServerUsername"));
    }

    @Test
    public void withoutTlsSaysSoTest() throws Exception {
        final Map<String, String> account = MailProfiles.accountPayload(
                new MobileConfig("localhost", "mark", "Mark", "mark@localhost", 1143, 1587, false, null).toXml());

        assertEquals("false", account.get("IncomingMailServerUseSSL"));
        assertEquals("false", account.get("OutgoingMailServerUseSSL"));
    }

    /**
     * The certificate rides along as a second payload, byte for byte; without one there is only
     * the mail account.
     */
    @Test
    public void carriesTheCertificateWhenGivenOneTest() throws Exception {
        final byte[] certificate = new byte[600];
        new Random(42).nextBytes(certificate);
        final String xml = new MobileConfig("mail.example.com", "mark", "Mark", "mark@example.com", 1993, 1465,
                true, certificate).toXml();

        assertArrayEquals(certificate, MailProfiles.certificate(xml).orElseThrow());
        assertTrue(xml.contains("<string>com.apple.security.root</string>"), xml);
        assertEquals("mark", MailProfiles.accountPayload(xml).get("IncomingMailServerUsername"));

        final String withoutCertificate = profile("mark", "Mark").toXml();
        assertTrue(MailProfiles.certificate(withoutCertificate).isEmpty());
    }

    /**
     * A full name is whatever an administrator typed: it must come out as text, not markup.
     */
    @Test
    public void escapesWhatItIsGivenTest() throws Exception {
        final String name = "Mark <b>&</b> \"Sons\" O'Neil";
        final String xml = profile("mark", name).toXml();

        // Quotes need no escaping in an element's text.
        assertTrue(xml.contains("Mark &lt;b&gt;&amp;&lt;/b&gt; \"Sons\" O'Neil"), xml);
        assertEquals(name, MailProfiles.accountPayload(xml).get("EmailAccountName"));
    }

    /**
     * A control character is not allowed in XML at all, escaped or not: it is replaced, so the
     * profile still parses.
     */
    @Test
    public void replacesControlCharactersTest() throws Exception {
        final String xml = profile("mark", "Mark\u0007Smith").toXml();

        assertEquals("Mark�Smith", MailProfiles.accountPayload(xml).get("EmailAccountName"));
    }

    /**
     * Installing a regenerated profile replaces the one already on the device, which goes by
     * these identifiers.
     */
    @Test
    public void identifiersAreStablePerUserAndServerTest() throws Exception {
        final String firstXml = profile("mark", "Mark").toXml();
        final String againXml = profile("mark", "Mark S.").toXml();
        final String otherXml = profile("alice", "Alice").toXml();
        final Map<String, String> first = MailProfiles.accountPayload(firstXml);
        final Map<String, String> again = MailProfiles.accountPayload(againXml);
        final Map<String, String> other = MailProfiles.accountPayload(otherXml);

        assertEquals(first.get("PayloadUUID"), again.get("PayloadUUID"));
        assertEquals(first.get("PayloadIdentifier"), again.get("PayloadIdentifier"));
        assertNotEquals(first.get("PayloadUUID"), other.get("PayloadUUID"));
    }

    private static MobileConfig profile(
            final String username,
            final String accountName) {
        return new MobileConfig("mail.example.com", username, accountName, username + "@example.com", 1993, 1465,
                true, null);
    }

}
