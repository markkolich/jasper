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
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import curacao.entities.CuracaoEntity;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.admin.AdminAuthenticator;
import jasper.components.users.UserAccountManager;
import jasper.controllers.api.AbstractAdminApiController;
import jasper.entities.users.User;
import jasper.filters.AllowedHostFilter;

import static curacao.annotations.Route.Method.DELETE;

/**
 * Remote Manager's utilities: actions on the whole server rather than one account.
 *
 * <pre>
 * DELETE /api/v1/admin/messages    delete every message in every mailbox of every user; the
 *                                  mailboxes stay. Answers {"users", "mailboxes", "messages"}.
 * </pre>
 *
 * <p>A DELETE, like every other destructive admin route: a page on another site can't send one
 * without the browser asking Jasper first, which it refuses.
 */
@Controller
public final class Utilities extends AbstractAdminApiController {

    private final UserAccountManager userAccountManager_;

    @Injectable
    public Utilities(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final AdminAuthenticator adminAuthenticator,
            final UserAccountManager userAccountManager) {
        super(jasperJacksonObjectMapper, adminAuthenticator);
        userAccountManager_ = userAccountManager;
    }

    @Route(value = "^/api/v1/admin/messages$",
            methods = DELETE,
            filters = AllowedHostFilter.class)
    public CuracaoEntity clearAllMail(
            final HttpRequest request,
            final HttpResponse response) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) throws Exception {
                return ok(userAccountManager_.clearAllMail(admin.username()));
            }
        }.execute();
    }

}
