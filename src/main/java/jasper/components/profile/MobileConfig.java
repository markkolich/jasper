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

import com.google.common.escape.Escaper;
import com.google.common.xml.XmlEscapers;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Generates an Apple configuration profile ({@code .mobileconfig}) that sets one user's account
 * up in Apple Mail on iOS and macOS, in place of typing in servers and ports by hand.
 *
 * <p>There is deliberately no password in it: the device asks for one when the profile is
 * installed, and uses it for both servers.
 *
 * <p>With a {@code certificate}, the profile also installs it on the device as a root
 * certificate, so the account and the certificate it needs arrive in one file. Installing a
 * certificate this way does not by itself make an iPhone or iPad trust it for TLS: that is
 * still switched on by hand, under Settings &gt; General &gt; About &gt; Certificate Trust
 * Settings.
 *
 * <p>{@code host}: the name or address the device reaches both servers at. {@code username}: the
 * account's login name. {@code accountName}: the person's name, as it appears on mail they send.
 * {@code emailAddress}: the address mail from this account is sent as. {@code imapPort}: the
 * incoming (IMAP) server's port. {@code smtpPort}: the outgoing (SMTP) server's port. {@code tls}:
 * whether both servers are to be reached over TLS. {@code certificate}: the self-signed certificate
 * the servers' chain ends in, DER encoded, or null when there is none to install (no TLS, or a
 * certificate devices trust already).
 */
public record MobileConfig(
        String host,
        String username,
        String accountName,
        String emailAddress,
        int imapPort,
        int smtpPort,
        boolean tls,
        @Nullable byte[] certificate) {

    /**
     * Every value goes into the profile as the text of a {@code <string>}. A control character
     * XML doesn't allow becomes U+FFFD, so the profile stays one a device can read.
     */
    private static final Escaper XML = XmlEscapers.xmlContentEscaper();

    public MobileConfig {
        checkNotNull(host, "host cannot be null.");
        checkNotNull(username, "username cannot be null.");
        checkNotNull(accountName, "accountName cannot be null.");
        checkNotNull(emailAddress, "emailAddress cannot be null.");
    }

    public String toXml() {
        // Stable UUIDs, so installing a regenerated profile replaces the old one.
        final String profileUuid = uuid("profile");
        final String mailUuid = uuid("mail");
        final String useTls = tls ? "<true/>" : "<false/>";

        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                  <key>PayloadContent</key>
                  <array>
                %s    <dict>
                      <key>EmailAccountDescription</key><string>%s</string>
                      <key>EmailAccountName</key><string>%s</string>
                      <key>EmailAccountType</key><string>EmailTypeIMAP</string>
                      <key>EmailAddress</key><string>%s</string>
                      <key>IncomingMailServerAuthentication</key><string>EmailAuthPassword</string>
                      <key>IncomingMailServerHostName</key><string>%s</string>
                      <key>IncomingMailServerPortNumber</key><integer>%d</integer>
                      <key>IncomingMailServerUseSSL</key>%s
                      <key>IncomingMailServerUsername</key><string>%s</string>
                      <key>OutgoingMailServerAuthentication</key><string>EmailAuthPassword</string>
                      <key>OutgoingMailServerHostName</key><string>%s</string>
                      <key>OutgoingMailServerPortNumber</key><integer>%d</integer>
                      <key>OutgoingMailServerUseSSL</key>%s
                      <key>OutgoingMailServerUsername</key><string>%s</string>
                      <key>OutgoingPasswordSameAsIncomingPassword</key><true/>
                      <key>PayloadDescription</key><string>Configures the mail account %s on %s</string>
                      <key>PayloadDisplayName</key><string>Jasper Mail (%s)</string>
                      <key>PayloadIdentifier</key><string>com.apple.mail.managed.%s</string>
                      <key>PayloadType</key><string>com.apple.mail.managed</string>
                      <key>PayloadUUID</key><string>%s</string>
                      <key>PayloadVersion</key><integer>1</integer>
                    </dict>
                  </array>
                  <key>PayloadDescription</key><string>%s</string>
                  <key>PayloadDisplayName</key><string>Jasper Mail (%s)</string>
                  <key>PayloadIdentifier</key><string>jasper.mail.%s</string>
                  <key>PayloadRemovalDisallowed</key><false/>
                  <key>PayloadType</key><string>Configuration</string>
                  <key>PayloadUUID</key><string>%s</string>
                  <key>PayloadVersion</key><integer>1</integer>
                </dict>
                </plist>
                """.formatted(
                certificatePayload(),
                // The account is listed on the device under its address.
                XML.escape(emailAddress), XML.escape(accountName), XML.escape(emailAddress),
                XML.escape(host), imapPort, useTls, XML.escape(username),
                XML.escape(host), smtpPort, useTls, XML.escape(username),
                XML.escape(username), XML.escape(host), XML.escape(username), mailUuid, mailUuid,
                XML.escape("Sets up the mail account " + username + " on the Jasper server at " + host
                        + ". You will be asked for the account's password."),
                XML.escape(username), profileUuid, profileUuid);
    }

    /**
     * The payload that installs the certificate, or nothing without one.
     */
    private String certificatePayload() {
        if (certificate == null) {
            return "";
        }

        final String certificateUuid = uuid("certificate");
        return """
                <dict>
                  <key>PayloadCertificateFileName</key><string>%s.cer</string>
                  <key>PayloadContent</key><data>%s</data>
                  <key>PayloadDescription</key><string>Lets this device verify the Jasper server at %s</string>
                  <key>PayloadDisplayName</key><string>Jasper certificate (%s)</string>
                  <key>PayloadIdentifier</key><string>com.apple.security.root.%s</string>
                  <key>PayloadType</key><string>com.apple.security.root</string>
                  <key>PayloadUUID</key><string>%s</string>
                  <key>PayloadVersion</key><integer>1</integer>
                </dict>
                """.formatted(XML.escape(host), Base64.getEncoder().encodeToString(certificate),
                XML.escape(host), XML.escape(host), certificateUuid, certificateUuid).indent(4);
    }

    private String uuid(
            final String kind) {
        return UUID.nameUUIDFromBytes(("jasper:" + kind + ":" + host + ":" + username)
                .getBytes(StandardCharsets.UTF_8)).toString().toUpperCase();
    }

}
