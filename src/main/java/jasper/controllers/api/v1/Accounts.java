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
import curacao.annotations.parameters.RequestBody;
import curacao.annotations.parameters.convenience.ContentType;
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import curacao.entities.CuracaoEntity;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.admin.AdminAuthenticator;
import jasper.components.agent.AgentRegistry;
import jasper.components.users.UserAccountManager;
import jasper.controllers.api.AbstractAdminApiController;
import jasper.entities.api.request.v1.CreateUserRequest;
import jasper.entities.api.request.v1.SetQuotaRequest;
import jasper.entities.api.request.v1.UpdateUserRequest;
import jasper.entities.api.response.v1.AccountResponse;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.users.AccountValidationException;
import jasper.filters.AllowedHostFilter;
import jasper.util.PathSegments;

import static curacao.annotations.Route.Method.DELETE;
import static curacao.annotations.Route.Method.POST;
import static curacao.annotations.Route.Method.PUT;
import static curacao.core.servlet.HttpStatus.SC_CONFLICT;
import static curacao.core.servlet.HttpStatus.SC_CREATED;

/**
 * Changes to user accounts, and things done to them, from Remote Manager. A change that is refused (a username
 * that's taken, a short password, locking yourself out) is a 400 that says why.
 *
 * <pre>
 * POST   /api/v1/admin/users                         create: {"username", "fullName", "password", "admin"}
 * PUT    /api/v1/admin/users/{username}              {"fullName", "enabled", "admin"}
 * PUT    /api/v1/admin/users/{username}/quota        {"storageMegabytes", "messages"}; null is unlimited
 * DELETE /api/v1/admin/users/{username}/sessions     disconnect the user's mail clients
 * DELETE /api/v1/admin/users/{username}              delete the user and all of their mail
 * POST   /api/v1/admin/users/{username}/test-message {}; Jasper writes to the user
 * </pre>
 */
@Controller
public final class Accounts extends AbstractAdminApiController {

    private static final String USER_ROUTE = "^/api/v1/admin/users/" + USERNAME_SEGMENT;

    private final UserAccountManager userAccountManager_;
    private final AgentRegistry agentRegistry_;

    @Injectable
    public Accounts(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final AdminAuthenticator adminAuthenticator,
            final UserAccountManager userAccountManager,
            final AgentRegistry agentRegistry) {
        super(jasperJacksonObjectMapper, adminAuthenticator);
        userAccountManager_ = userAccountManager;
        agentRegistry_ = agentRegistry;
    }

    @Route(value = "^/api/v1/admin/users$",
            methods = POST,
            filters = AllowedHostFilter.class)
    public CuracaoEntity create(
            final HttpRequest request,
            final HttpResponse response,
            @ContentType final String contentType,
            @RequestBody final CreateUserRequest account) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) throws Exception {
                requireJson(contentType);
                final User user = userAccountManager_.createUser(account.username(), account.password(),
                        account.fullName(), account.admin());

                return status(SC_CREATED, new AccountResponse(user.username()));
            }
        }.execute();
    }

    @Route(value = USER_ROUTE + "$",
            methods = PUT,
            filters = AllowedHostFilter.class)
    public CuracaoEntity update(
            final HttpRequest request,
            final HttpResponse response,
            @Path("username") final String encodedUsername,
            @RequestBody final UpdateUserRequest properties) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) {
                if (properties.enabled() == null || properties.admin() == null) {
                    throw new AccountValidationException("Both 'enabled' and 'admin' are required.");
                }

                final String username = PathSegments.decode(encodedUsername);
                userAccountManager_.updateGeneral(admin.username(), username, properties.fullName(),
                        properties.enabled(), properties.admin());

                return ok(new AccountResponse(username));
            }
        }.execute();
    }

    @Route(value = USER_ROUTE + "/quota$",
            methods = PUT,
            filters = AllowedHostFilter.class)
    public CuracaoEntity setQuota(
            final HttpRequest request,
            final HttpResponse response,
            @Path("username") final String encodedUsername,
            @RequestBody final SetQuotaRequest quota) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) throws Exception {
                final String username = PathSegments.decode(encodedUsername);
                userAccountManager_.setQuota(username, quota.storageMegabytes(), quota.messages());

                return ok(new AccountResponse(username));
            }
        }.execute();
    }

    @Route(value = USER_ROUTE + "/sessions$",
            methods = DELETE,
            filters = AllowedHostFilter.class)
    public CuracaoEntity disconnect(
            final HttpRequest request,
            final HttpResponse response,
            @Path("username") final String encodedUsername) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) {
                final String username = PathSegments.decode(encodedUsername);
                userAccountManager_.disconnect(username);

                return ok(new AccountResponse(username));
            }
        }.execute();
    }

    @Route(value = USER_ROUTE + "$",
            methods = DELETE,
            filters = AllowedHostFilter.class)
    public CuracaoEntity delete(
            final HttpRequest request,
            final HttpResponse response,
            @Path("username") final String encodedUsername) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) throws Exception {
                final String username = PathSegments.decode(encodedUsername);
                userAccountManager_.deleteUser(admin.username(), username);

                return ok(new AccountResponse(username));
            }
        }.execute();
    }

    /**
     * Has Jasper's own agent write to the user, as a check that mail reaches them. A user over
     * quota gets nothing: a 409 that says why.
     */
    @Route(value = USER_ROUTE + "/test-message$",
            methods = POST,
            filters = AllowedHostFilter.class)
    public CuracaoEntity sendTestMessage(
            final HttpRequest request,
            final HttpResponse response,
            @ContentType final String contentType,
            @Path("username") final String encodedUsername) throws Exception {
        return new AbstractAdminApiClosure(request, response) {
            @Override
            public CuracaoEntity authorized(
                    final User admin) throws Exception {
                requireJson(contentType);
                final User user = userAccountManager_.getUser(PathSegments.decode(encodedUsername));
                final DeliveryResult result = agentRegistry_.getJasperAgent().sendTestMessage(user,
                        admin.username());
                if (!result.delivered()) {
                    throw new ApiException(SC_CONFLICT, "Jasper couldn't deliver the test message to "
                            + user.username() + ": " + result.error());
                }

                return ok(new AccountResponse(user.username()));
            }
        }.execute();
    }

}
