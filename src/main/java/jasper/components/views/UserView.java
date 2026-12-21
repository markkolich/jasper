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
import jasper.entities.users.MailboxSummary;

import javax.annotation.Nullable;
import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * One user's page.
 *
 * <p>{@code self}: whether this is the administrator looking at it, who can't disable, demote
 * or delete their own account.
 *
 * <p>Part of what Remote Manager shows, as JSON the Vue front end draws the page from; sizes and
 * times come formatted for display. Built by {@link Views}.
 */
public record UserView(
        String username,
        @Nullable String fullName,
        boolean enabled,
        boolean admin,
        boolean self,
        String created,
        String lastLogin,
        Quota quota,
        List<MailboxSummary> mailboxes,
        List<Session> sessions) implements ApiResponse {

    public UserView {
        checkNotNull(username, "username cannot be null.");
        checkNotNull(created, "created cannot be null.");
        checkNotNull(lastLogin, "lastLogin cannot be null.");
        checkNotNull(quota, "quota cannot be null.");
        checkNotNull(mailboxes, "mailboxes cannot be null.");
        checkNotNull(sessions, "sessions cannot be null.");
    }

    /**
     * A user's quota usage and limits.
     *
     * <p>{@code storagePercent}: percent of the storage limit used (0-100), or -1 when unlimited.
     * {@code storageLimitMegabytes}: the limit as the edit form takes it, or null when unlimited.
     * {@code messagesPercent}: percent of the message limit used (0-100), or -1 when unlimited.
     * {@code messagesLimitValue}: the limit as the edit form takes it, or null when unlimited.
     */
    public record Quota(
            String storageUsed,
            String storageLimit,
            int storagePercent,
            @Nullable Long storageLimitMegabytes,
            long messagesUsed,
            String messagesLimit,
            int messagesPercent,
            @Nullable Long messagesLimitValue) {

        public Quota {
            checkNotNull(storageUsed, "storageUsed cannot be null.");
            checkNotNull(storageLimit, "storageLimit cannot be null.");
            checkNotNull(messagesLimit, "messagesLimit cannot be null.");
        }

    }

    /**
     * One open IMAP connection.
     */
    public record Session(
            String remoteAddress,
            String listener,
            String connectedAt,
            boolean encrypted) {

        public Session {
            checkNotNull(remoteAddress, "remoteAddress cannot be null.");
            checkNotNull(listener, "listener cannot be null.");
            checkNotNull(connectedAt, "connectedAt cannot be null.");
        }

    }

}
