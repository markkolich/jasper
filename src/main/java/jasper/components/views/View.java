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

package jasper.components.views;

import jasper.entities.users.MailboxSummary;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What each Remote Manager page shows, as records: the JSON ({@code /api/v1/admin/server},
 * {@code /api/v1/admin/users} and so on) the Vue front end in {@code src/main/webapp} draws the
 * pages from. Sizes and times come formatted for display, so the front end does no date or
 * number formatting of its own.
 */
public final class View {

    private View() {
    }

    /**
     * The server information page.
     *
     * <p>{@code startTls}: whether the standard IMAP listener offers STARTTLS. {@code requireSsl}:
     * whether a password is refused until the connection is encrypted. {@code connections}: open
     * IMAP connections, across all listeners. {@code smtpStartTls}: whether the SMTP submission
     * listener offers STARTTLS.
     */
    public record Server(
            String serverName,
            String version,
            String buildNumber,
            String buildTimestamp,
            String started,
            String uptime,
            List<String> imapListeners,
            List<String> imapsListeners,
            boolean startTls,
            boolean requireSsl,
            long connections,
            List<String> smtpListeners,
            List<String> smtpsListeners,
            boolean smtpStartTls,
            int users,
            int admins,
            String mailboxBackend,
            String javaVersion,
            String operatingSystem,
            String heapUsed,
            String heapMax) {

    }

    /**
     * The user list page.
     *
     * <p>{@code agents}: Jasper's mail agents, listed with the users though they aren't accounts.
     */
    public record Users(
            List<UserRow> users,
            List<AgentRow> agents) {

    }

    /**
     * One of Jasper's mail agents.
     *
     * <p>{@code address}: the agent at the first local domain; it answers at every local domain.
     */
    public record AgentRow(
            String name,
            String address) {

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

    }

    /**
     * One user's page.
     *
     * <p>{@code self}: whether this is the administrator looking at it, who can't disable, demote
     * or delete their own account.
     */
    public record User(
            String username,
            @Nullable String fullName,
            boolean enabled,
            boolean admin,
            boolean self,
            String created,
            String lastLogin,
            Quota quota,
            List<MailboxSummary> mailboxes,
            List<Session> sessions) {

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

    }

    /**
     * One open IMAP connection.
     */
    public record Session(
            String remoteAddress,
            String listener,
            String connectedAt,
            boolean encrypted) {

    }

    /**
     * The diagnostics page: the running server's internals, totals across every mailbox, the
     * JVM, and every metric JAMES has recorded since startup.
     */
    public record Diagnostics(
            List<Row> server,
            List<Row> mail,
            List<Row> jvm,
            List<Metric> metrics) {

    }

    /**
     * One line of a diagnostics table.
     */
    public record Row(
            String label,
            String value) {

    }

    /**
     * One metric from the registry JAMES writes to (timers per IMAP and SMTP command, and so on).
     *
     * <p>{@code type}: timer, meter, counter, histogram or gauge. {@code count}: how many times it
     * was recorded, or null for a gauge. {@code value}: the rest of what it measures, already
     * formatted (for a timer: mean, 99th percentile and slowest).
     */
    public record Metric(
            String name,
            String type,
            @Nullable Long count,
            String value) {

    }

    /**
     * The configuration page: every setting, in sections, as Jasper started with it.
     */
    public record Configuration(
            List<ConfigSection> sections) {

    }

    /**
     * A group of settings.
     */
    public record ConfigSection(
            String name,
            List<Setting> settings) {

    }

    /**
     * One setting.
     *
     * <p>{@code key}: the full config key, e.g. {@code jasper.imap.hello-name}. {@code label}: what
     * it is, in words. {@code value}: its value, formatted for reading (never a secret).
     * {@code source}: where the value came from: "default", the config file's name (e.g.
     * "jasper.conf"), or "system properties".
     */
    public record Setting(
            String key,
            String label,
            String value,
            String source) {

    }

}
