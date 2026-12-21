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

package jasper.controllers.api.v1;

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.Path;
import jasper.annotations.Admin;
import jasper.components.config.ConfigSummary;
import jasper.components.views.ConfigurationView;
import jasper.components.views.DiagnosticsView;
import jasper.components.views.ServerView;
import jasper.components.views.UserView;
import jasper.components.views.UsersView;
import jasper.components.views.Views;
import jasper.controllers.AbstractAdminController;
import jasper.entities.users.User;
import jasper.util.PathSegments;

import static curacao.annotations.Route.Method.GET;

/**
 * What each Remote Manager page shows, as JSON: one route per page, serving exactly the
 * {@link View} record the page draws.
 *
 * <pre>
 * GET /api/v1/admin/server              server information
 * GET /api/v1/admin/users               the user list
 * GET /api/v1/admin/users/{username}    one user: properties, quota, folders, open sessions
 * GET /api/v1/admin/config              every setting, and where each came from
 * GET /api/v1/admin/diagnostics         internals, totals, the JVM, and JAMES's metrics
 * </pre>
 */
@Controller
public final class Dashboard extends AbstractAdminController {

    private final Views views_;
    private final ConfigSummary configSummary_;

    @Injectable
    public Dashboard(
            final Views views,
            final ConfigSummary configSummary) {
        views_ = views;
        configSummary_ = configSummary;
    }

    @Route(value = "^/api/v1/admin/server$",
            methods = GET)
    public ServerView server() {
        return views_.server();
    }

    @Route(value = "^/api/v1/admin/users$",
            methods = GET)
    public UsersView users() throws Exception {
        return views_.users();
    }

    @Route(value = "^/api/v1/admin/users/" + USERNAME_PATH + "$",
            methods = GET)
    public UserView user(
            @Admin final User admin,
            @Path("username") final String username) throws Exception {
        return views_.user(PathSegments.decode(username), admin.username());
    }

    @Route(value = "^/api/v1/admin/config$",
            methods = GET)
    public ConfigurationView config() {
        return configSummary_.getConfiguration();
    }

    @Route(value = "^/api/v1/admin/diagnostics$",
            methods = GET)
    public DiagnosticsView diagnostics() throws Exception {
        return views_.diagnostics();
    }

}
