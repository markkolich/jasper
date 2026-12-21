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
import curacao.annotations.parameters.RequestBody;
import curacao.entities.ResponseEntity;
import jasper.annotations.Admin;
import jasper.components.agent.AgentRegistry;
import jasper.components.users.UserAccountManager;
import jasper.controllers.AbstractAdminController;
import jasper.entities.api.request.v1.CreateUserRequest;
import jasper.entities.api.request.v1.SetQuotaRequest;
import jasper.entities.api.request.v1.UpdateUserRequest;
import jasper.entities.api.response.v1.AccountResponse;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.users.AccountValidationException;
import jasper.filters.JsonContentTypeFilter;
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
public final class Accounts extends AbstractAdminController {

    private static final String USER_ROUTE = "^/api/v1/admin/users/" + USERNAME_PATH;

    private final UserAccountManager userAccountManager_;
    private final AgentRegistry agentRegistry_;

    @Injectable
    public Accounts(
            final UserAccountManager userAccountManager,
            final AgentRegistry agentRegistry) {
        userAccountManager_ = userAccountManager;
        agentRegistry_ = agentRegistry;
    }

    @Route(value = "^/api/v1/admin/users$",
            methods = POST,
            filters = JsonContentTypeFilter.class)
    public ResponseEntity<AccountResponse> create(
            @RequestBody final CreateUserRequest account) throws Exception {
        final User user = userAccountManager_.createUser(account.username(), account.password(),
                account.fullName(), account.admin());

        final AccountResponse created = new AccountResponse(user.username());

        return ResponseEntity.status(SC_CREATED).body(created);
    }

    @Route(value = USER_ROUTE + "$",
            methods = PUT)
    public AccountResponse update(
            @Admin final User admin,
            @Path("username") final String encodedUsername,
            @RequestBody final UpdateUserRequest properties) {
        if (properties.enabled() == null || properties.admin() == null) {
            throw new AccountValidationException("Both 'enabled' and 'admin' are required.");
        }

        final String username = PathSegments.decode(encodedUsername);
        userAccountManager_.updateGeneral(admin.username(), username, properties.fullName(),
                properties.enabled(), properties.admin());

        return new AccountResponse(username);
    }

    @Route(value = USER_ROUTE + "/quota$",
            methods = PUT)
    public AccountResponse setQuota(
            @Path("username") final String encodedUsername,
            @RequestBody final SetQuotaRequest quota) throws Exception {
        final String username = PathSegments.decode(encodedUsername);
        userAccountManager_.setQuota(username, quota.storageMegabytes(), quota.messages());

        return new AccountResponse(username);
    }

    @Route(value = USER_ROUTE + "/sessions$",
            methods = DELETE)
    public AccountResponse disconnect(
            @Path("username") final String encodedUsername) {
        final String username = PathSegments.decode(encodedUsername);
        userAccountManager_.disconnect(username);

        return new AccountResponse(username);
    }

    @Route(value = USER_ROUTE + "$",
            methods = DELETE)
    public AccountResponse delete(
            @Admin final User admin,
            @Path("username") final String encodedUsername) throws Exception {
        final String username = PathSegments.decode(encodedUsername);
        userAccountManager_.deleteUser(admin.username(), username);

        return new AccountResponse(username);
    }

    /**
     * Has Jasper's own agent write to the user, as a check that mail reaches them. A user over
     * quota gets nothing: a 409 that says why.
     */
    @Route(value = USER_ROUTE + "/test-message$",
            methods = POST,
            filters = JsonContentTypeFilter.class)
    public AccountResponse sendTestMessage(
            @Admin final User admin,
            @Path("username") final String encodedUsername) throws Exception {
        final User user = userAccountManager_.getUser(PathSegments.decode(encodedUsername));
        final DeliveryResult result = agentRegistry_.getJasperAgent().sendTestMessage(user,
                admin.username());
        if (!result.delivered()) {
            throw new ApiException(SC_CONFLICT, "Jasper couldn't deliver the test message to "
                    + user.username() + ": " + result.error());
        }

        return new AccountResponse(user.username());
    }

}
