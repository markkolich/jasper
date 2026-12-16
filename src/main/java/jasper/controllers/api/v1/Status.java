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

import com.google.common.collect.ImmutableList;
import com.kolich.buildversion.BuildVersion;
import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesImapServer;
import jasper.components.smtp.JamesSmtpServer;
import jasper.components.users.UserRepository;
import jasper.controllers.api.AbstractApiController;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.entities.api.response.v1.StatusResponse;
import jasper.entities.users.User;
import jasper.filters.AllowedHostFilter;

import java.net.InetSocketAddress;
import java.util.List;

import static curacao.annotations.Route.Method.GET;

@Controller
public final class Status extends AbstractApiController {

    private final ImapConfig imapConfig_;
    private final JamesImapServer imapServer_;
    private final JamesSmtpServer smtpServer_;
    private final UserRepository userRepository_;

    @Injectable
    public Status(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final ImapConfig imapConfig,
            final JamesImapServer imapServer,
            final JamesSmtpServer smtpServer,
            final UserRepository userRepository) {
        super(jasperJacksonObjectMapper);
        imapConfig_ = imapConfig;
        imapServer_ = imapServer;
        smtpServer_ = smtpServer;
        userRepository_ = userRepository;
    }

    @Route(value = "^/api/v1/status$",
            methods = GET,
            filters = AllowedHostFilter.class)
    public ApiResponseEntity<StatusResponse> status() {
        final BuildVersion buildVersion = BuildVersion.getInstance();
        final List<User> users = userRepository_.getUsers();

        return ok(new StatusResponse(
                buildVersion.getVersion(),
                buildVersion.getBuildNumber(),
                new StatusResponse.Imap(
                        toStrings(imapServer_.getListenAddresses()),
                        toStrings(imapServer_.getImapsListenAddresses()),
                        imapServer_.isStartTlsSupported(),
                        imapConfig_.isSslRequired(),
                        imapServer_.getConnectionCount()),
                new StatusResponse.Smtp(
                        toStrings(smtpServer_.getListenAddresses()),
                        toStrings(smtpServer_.getSmtpsListenAddresses()),
                        smtpServer_.isStartTlsSupported()),
                users.size()));
    }

    private static List<String> toStrings(
            final List<InetSocketAddress> addresses) {
        return addresses.stream()
                .map(InetSocketAddress::toString)
                .collect(ImmutableList.toImmutableList());
    }

}
