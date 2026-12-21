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

package jasper.components.views;

import jasper.entities.api.response.ApiResponse;

import javax.annotation.Nullable;
import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * The user list page.
 *
 * <p>{@code agents}: Jasper's mail agents, listed with the users though they aren't accounts.
 *
 * <p>Part of what Remote Manager shows, as JSON the Vue front end draws the page from; sizes and
 * times come formatted for display. Built by {@link Views}.
 */
public record UsersView(
        List<UserRow> users,
        List<AgentRow> agents) implements ApiResponse {

    public UsersView {
        checkNotNull(users, "users cannot be null.");
        checkNotNull(agents, "agents cannot be null.");
    }

    /**
     * One row of the user list.
     *
     * <p>{@code address}: the user's mail address: the username when it is one, otherwise the
     * username at the first local domain. {@code sessions}: the user's open IMAP connections.
     */
    public record UserRow(
            String username,
            @Nullable String fullName,
            String address,
            boolean enabled,
            boolean admin,
            String lastLogin,
            long messages,
            String storageUsed,
            String storageLimit,
            int sessions) {

        public UserRow {
            checkNotNull(username, "username cannot be null.");
            checkNotNull(address, "address cannot be null.");
            checkNotNull(lastLogin, "lastLogin cannot be null.");
            checkNotNull(storageUsed, "storageUsed cannot be null.");
            checkNotNull(storageLimit, "storageLimit cannot be null.");
        }

    }

    /**
     * One of Jasper's mail agents.
     *
     * <p>{@code address}: the agent at the first local domain; it answers at every local domain.
     */
    public record AgentRow(
            String name,
            String address) {

        public AgentRow {
            checkNotNull(name, "name cannot be null.");
            checkNotNull(address, "address cannot be null.");
        }

    }

}
