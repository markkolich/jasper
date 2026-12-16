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

package jasper.controllers.api.v1;

import com.google.common.net.HttpHeaders;
import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.Path;
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import curacao.entities.CuracaoEntity;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.admin.AdminAuthenticator;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesImapServer;
import jasper.components.profile.MobileConfig;
import jasper.components.profile.ServerCertificate;
import jasper.components.smtp.JamesSmtpServer;
import jasper.components.smtp.SmtpConfig;
import jasper.components.users.UserRepository;
import jasper.controllers.api.AbstractAdminApiController;
import jasper.entities.api.response.MobileConfigEntity;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.api.ApiNotFoundException;
import jasper.filters.AllowedHostFilter;
import jasper.util.PathSegments;
import jasper.util.Usernames;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.stream.Stream;

import static curacao.annotations.Route.Method.GET;
import static curacao.core.servlet.HttpStatus.SC_CONFLICT;

/**
 * A user's mail settings as an Apple configuration profile, which Apple Mail on iOS and macOS
 * installs in place of typing in servers and ports by hand.
 *
 * <pre>
 * curl -o mark.mobileconfig http://localhost:8080/jasper/api/v1/users/mark/mobileconfig
 * GET /api/v1/admin/users/mark/mobileconfig      the same, behind an administrator's login
 * </pre>
 *
 * <p>The profile names the server by {@code jasper.imap.hello-name}, so that has to be a name
 * the device can reach (and, with TLS, one the certificate covers). It points at the implicit
 * TLS listeners when TLS is enabled, and otherwise at the plain text ones. When the server's
 * certificate is self-signed the profile carries it too ({@link ServerCertificate}). It holds no
 * password and nothing secret, so like the rest of this API it needs no login.
 */
@Controller
public final class Profiles extends AbstractAdminApiController {

    private final ImapConfig imapConfig_;
    private final SmtpConfig smtpConfig_;
    private final JamesImapServer imapServer_;
    private final JamesSmtpServer smtpServer_;
    private final UserRepository userRepository_;
    private final ServerCertificate serverCertificate_;

    @Injectable
    public Profiles(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final AdminAuthenticator adminAuthenticator,
            final ImapConfig imapConfig,
            final SmtpConfig smtpConfig,
            final JamesImapServer imapServer,
            final JamesSmtpServer smtpServer,
            final UserRepository userRepository,
            final ServerCertificate serverCertificate) {
        super(jasperJacksonObjectMapper, adminAuthenticator);
        imapConfig_ = imapConfig;
        smtpConfig_ = smtpConfig;
        imapServer_ = imapServer;
        smtpServer_ = smtpServer;
        userRepository_ = userRepository;
        serverCertificate_ = serverCertificate;
    }

    /**
     * The user's iOS/macOS profile. AirDrop it to the device (or open it there) and install it
     * in Settings.
     */
    @Route(value = "^/api/v1/users/" + USERNAME_SEGMENT + "/mobileconfig$",
            methods = GET,
            filters = AllowedHostFilter.class)
    public CuracaoEntity getMobileConfigForUser(
            @Path("username") final String encodedUsername,
            final HttpResponse response) {
        return toMobileConfig(encodedUsername, response);
    }

    /**
     * The same profile, for Remote Manager's own links: under the admin API, so that a reverse
     * proxy can serve Remote Manager in full without also passing the open API through.
     */
    @Route(value = "^/api/v1/admin/users/" + USERNAME_SEGMENT + "/mobileconfig$",
            methods = GET,
            filters = AllowedHostFilter.class)
    public CuracaoEntity getMobileConfigForUserAsAdmin(
            final HttpRequest request,
            final HttpResponse response,
            @Path("username") final String encodedUsername) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) {
                return toMobileConfig(encodedUsername, response);
            }
        }.execute();
    }

    private CuracaoEntity toMobileConfig(
            final String encodedUsername,
            final HttpResponse response) {
        final String username = PathSegments.decode(encodedUsername);
        final User user = toUser(username);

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
        // Saved as <username>.mobileconfig, not as the URL's last segment ("mobileconfig").
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, MobileConfigEntity.contentDisposition(user.username()));

        return new MobileConfigEntity(profile.toXml());
    }

    private User toUser(
            final String username) {
        return Usernames.parse(username)
                .flatMap(userRepository_::getUser)
                .orElseThrow(() -> new ApiNotFoundException("Found no user: " + username));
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
                .orElseThrow(() -> new ApiException(SC_CONFLICT, "A mail profile needs an outgoing server, "
                        + "and the SMTP listeners are turned off ('jasper.smtp.bind')."));
    }

}
