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
import curacao.annotations.parameters.Path;
import curacao.entities.CuracaoEntity;
import jasper.annotations.Admin;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.config.ConfigSummary;
import jasper.components.views.View;
import jasper.components.views.Views;
import jasper.controllers.api.AbstractApiController;
import jasper.entities.users.User;
import jasper.filters.AdminApiAuthenticationFilter;
import jasper.filters.AllowedHostFilter;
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
public final class Dashboard extends AbstractApiController {

    private final Views views_;
    private final ConfigSummary configSummary_;

    @Injectable
    public Dashboard(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final Views views,
            final ConfigSummary configSummary) {
        super(jasperJacksonObjectMapper);
        views_ = views;
        configSummary_ = configSummary;
    }

    @Route(value = "^/api/v1/admin/server$",
            methods = GET,
            filters = {AllowedHostFilter.class, AdminApiAuthenticationFilter.class})
    public CuracaoEntity server() {
        return ok(views_.server());
    }

    @Route(value = "^/api/v1/admin/users$",
            methods = GET,
            filters = {AllowedHostFilter.class, AdminApiAuthenticationFilter.class})
    public CuracaoEntity users() throws Exception {
        return ok(views_.users());
    }

    @Route(value = "^/api/v1/admin/users/" + USERNAME_SEGMENT + "$",
            methods = GET,
            filters = {AllowedHostFilter.class, AdminApiAuthenticationFilter.class})
    public CuracaoEntity user(
            @Admin final User admin,
            @Path("username") final String username) throws Exception {
        return ok(views_.user(PathSegments.decode(username), admin.username()));
    }

    @Route(value = "^/api/v1/admin/config$",
            methods = GET,
            filters = {AllowedHostFilter.class, AdminApiAuthenticationFilter.class})
    public CuracaoEntity config() {
        return ok(configSummary_.getConfiguration());
    }

    @Route(value = "^/api/v1/admin/diagnostics$",
            methods = GET,
            filters = {AllowedHostFilter.class, AdminApiAuthenticationFilter.class})
    public CuracaoEntity diagnostics() throws Exception {
        return ok(views_.diagnostics());
    }

}
