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

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesImapServer;
import jasper.components.smtp.JamesSmtpServer;
import jasper.controllers.api.AbstractApiController;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.entities.api.response.v1.TlsReloadResponse;
import jasper.exceptions.api.ApiException;
import jasper.filters.AllowedHostFilter;

import static curacao.annotations.Route.Method.POST;
import static curacao.core.servlet.HttpStatus.SC_CONFLICT;

/**
 * Reload the TLS certificate from disk after it has been renewed (e.g. by certbot), without
 * restarting the server and dropping every IMAP connection.
 *
 * <pre>
 * curl -X POST http://localhost:8080/jasper/api/v1/tls/reload
 * </pre>
 */
@Controller
public final class Tls extends AbstractApiController {

    private final ImapConfig imapConfig_;
    private final JamesImapServer imapServer_;
    private final JamesSmtpServer smtpServer_;

    @Injectable
    public Tls(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final ImapConfig imapConfig,
            final JamesImapServer imapServer,
            final JamesSmtpServer smtpServer) {
        super(jasperJacksonObjectMapper);
        imapConfig_ = imapConfig;
        imapServer_ = imapServer;
        smtpServer_ = smtpServer;
    }

    @Route(value = "^/api/v1/tls/reload$",
            methods = POST,
            filters = AllowedHostFilter.class)
    public ApiResponseEntity<TlsReloadResponse> reload() throws Exception {
        if (!imapConfig_.isTlsEnabled()) {
            throw new ApiException(SC_CONFLICT, "TLS is not enabled.");
        }

        imapServer_.reloadTlsCertificates();
        smtpServer_.reloadTlsCertificates();

        return ok(new TlsReloadResponse(true));
    }

}
