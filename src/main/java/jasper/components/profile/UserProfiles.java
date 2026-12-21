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

import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesImapServer;
import jasper.components.smtp.JamesSmtpServer;
import jasper.components.smtp.SmtpConfig;
import jasper.components.users.UserRepository;
import jasper.entities.api.response.MobileConfigEntity;
import jasper.entities.users.User;
import jasper.exceptions.profile.NoOutgoingServerException;
import jasper.exceptions.users.UserNotFoundException;
import jasper.util.Usernames;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.stream.Stream;

/**
 * A user's mail settings as an Apple configuration profile ({@link MobileConfig}), which Apple
 * Mail on iOS and macOS installs in place of typing in servers and ports by hand. The open API and
 * the admin API both serve it.
 *
 * <p>The profile names the server by {@code jasper.imap.hello-name}, so that has to be a name
 * the device can reach (and, with TLS, one the certificate covers). It points at the implicit
 * TLS listeners when TLS is enabled, and otherwise at the plain text ones. When the server's
 * certificate is self-signed the profile carries it too ({@link ServerCertificate}). It holds no
 * password and nothing secret.
 */
@Component
public final class UserProfiles {

    private final ImapConfig imapConfig_;
    private final SmtpConfig smtpConfig_;
    private final JamesImapServer imapServer_;
    private final JamesSmtpServer smtpServer_;
    private final UserRepository userRepository_;
    private final ServerCertificate serverCertificate_;

    @Injectable
    public UserProfiles(
            final ImapConfig imapConfig,
            final SmtpConfig smtpConfig,
            final JamesImapServer imapServer,
            final JamesSmtpServer smtpServer,
            final UserRepository userRepository,
            final ServerCertificate serverCertificate) {
        imapConfig_ = imapConfig;
        smtpConfig_ = smtpConfig;
        imapServer_ = imapServer;
        smtpServer_ = smtpServer;
        userRepository_ = userRepository;
        serverCertificate_ = serverCertificate;
    }

    /**
     * The profile of the user named {@code username} (as typed, not percent-encoded), saved as
     * {@code <username>.mobileconfig}.
     */
    public MobileConfigEntity getMobileConfig(
            final String username) {
        final User user = Usernames.parse(username)
                .flatMap(userRepository_::getUser)
                .orElseThrow(() -> new UserNotFoundException("Found no user: " + username));

        final String host = imapConfig_.getHelloName();
        final MobileConfig profile = new MobileConfig(
                host,
                user.username(),
                (user.fullName() == null) ? user.username() : user.fullName(),
                toEmailAddress(user, host),
                firstPort(imapServer_.getImapsListenAddresses(), imapServer_.getListenAddresses()),
                firstPort(smtpServer_.getSmtpsListenAddresses(), smtpServer_.getListenAddresses()),
                imapConfig_.isTlsEnabled(),
                serverCertificate_.getSelfSigned().orElse(null));

        return new MobileConfigEntity(user.username(), profile.toXml());
    }

    /**
     * The address mail from this account is sent as: one that mail submission delivers back
     * to the same user, i.e. the username itself, or the username at a local domain.
     */
    private String toEmailAddress(
            final User user,
            final String host) {
        if (user.username().contains("@")) {
            return user.username();
        }

        return user.username() + "@" + smtpConfig_.getLocalDomains().stream().findFirst().orElse(host);
    }

    /**
     * The port of the implicit TLS listener when there is one, otherwise of the standard one.
     * IMAP always has a listener; SMTP has none when both of its bind lists are empty.
     */
    private static int firstPort(
            final List<InetSocketAddress> implicitTls,
            final List<InetSocketAddress> standard) {
        return Stream.concat(implicitTls.stream(), standard.stream())
                .findFirst()
                .map(InetSocketAddress::getPort)
                .orElseThrow(() -> new NoOutgoingServerException("A mail profile needs an outgoing server, "
                        + "and the SMTP listeners are turned off ('jasper.smtp.bind')."));
    }

}
