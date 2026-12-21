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

package jasper.entities.users;

import org.apache.james.core.Username;

import javax.annotation.Nullable;
import java.time.Instant;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * A mail user account, held in memory by {@link jasper.components.users.InMemoryUserRepository}.
 * The password is a bcrypt hash, never plain text.
 *
 * <p>{@code fullName}: display name, or null. {@code enabled}: whether the account may log in (IMAP
 * and the admin UI). {@code admin}: whether the account may log in to the admin UI.
 * {@code quotaStorageBytes}: maximum total size of all messages, or null for unlimited.
 * {@code quotaMessages}: maximum number of messages, or null for unlimited.
 */
public record User(
        String username,
        String passwordHash,
        @Nullable String fullName,
        boolean enabled,
        boolean admin,
        @Nullable Long quotaStorageBytes,
        @Nullable Long quotaMessages,
        Instant createdAt) {

    /**
     * Keeps the username as JAMES spells it, lower case, however it was typed: the same account
     * whether it is named in configuration, a session, a URL or a login.
     */
    public User {
        checkNotNull(username, "username cannot be null.");
        checkNotNull(passwordHash, "passwordHash cannot be null.");
        checkNotNull(createdAt, "createdAt cannot be null.");

        username = Username.of(username).asString();
    }

    public Username toUsername() {
        return Username.of(username);
    }

    public User withGeneral(
            @Nullable final String newFullName,
            final boolean newEnabled,
            final boolean newAdmin) {
        return new User(username, passwordHash, newFullName, newEnabled, newAdmin, quotaStorageBytes, quotaMessages,
                createdAt);
    }

    public User withQuota(
            @Nullable final Long newQuotaStorageBytes,
            @Nullable final Long newQuotaMessages) {
        return new User(username, passwordHash, fullName, enabled, admin, newQuotaStorageBytes, newQuotaMessages,
                createdAt);
    }

}
