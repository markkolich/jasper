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

import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * The server information page.
 *
 * <p>{@code startTls}: whether the standard IMAP listener offers STARTTLS. {@code requireSsl}:
 * whether a password is refused until the connection is encrypted. {@code connections}: open
 * IMAP connections, across all listeners. {@code smtpStartTls}: whether the SMTP submission
 * listener offers STARTTLS.
 *
 * <p>Part of what Remote Manager shows, as JSON the Vue front end draws the page from; sizes and
 * times come formatted for display. Built by {@link Views}.
 */
public record ServerView(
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
        String heapMax) implements ApiResponse {

    public ServerView {
        checkNotNull(serverName, "serverName cannot be null.");
        checkNotNull(version, "version cannot be null.");
        checkNotNull(buildNumber, "buildNumber cannot be null.");
        checkNotNull(buildTimestamp, "buildTimestamp cannot be null.");
        checkNotNull(started, "started cannot be null.");
        checkNotNull(uptime, "uptime cannot be null.");
        checkNotNull(imapListeners, "imapListeners cannot be null.");
        checkNotNull(imapsListeners, "imapsListeners cannot be null.");
        checkNotNull(smtpListeners, "smtpListeners cannot be null.");
        checkNotNull(smtpsListeners, "smtpsListeners cannot be null.");
        checkNotNull(mailboxBackend, "mailboxBackend cannot be null.");
        checkNotNull(javaVersion, "javaVersion cannot be null.");
        checkNotNull(operatingSystem, "operatingSystem cannot be null.");
        checkNotNull(heapUsed, "heapUsed cannot be null.");
        checkNotNull(heapMax, "heapMax cannot be null.");
    }

    /**
     * Builds a {@code ServerView}, each value named; the record's constructor checks that
     * every one that isn't {@code @Nullable} was set.
     */
    public static final class Builder {

        private String serverName_;
        private String version_;
        private String buildNumber_;
        private String buildTimestamp_;
        private String started_;
        private String uptime_;
        private List<String> imapListeners_;
        private List<String> imapsListeners_;
        private boolean startTls_;
        private boolean requireSsl_;
        private long connections_;
        private List<String> smtpListeners_;
        private List<String> smtpsListeners_;
        private boolean smtpStartTls_;
        private int users_;
        private int admins_;
        private String mailboxBackend_;
        private String javaVersion_;
        private String operatingSystem_;
        private String heapUsed_;
        private String heapMax_;

        public Builder setServerName(
                final String serverName) {
            serverName_ = serverName;
            return this;
        }

        public Builder setVersion(
                final String version) {
            version_ = version;
            return this;
        }

        public Builder setBuildNumber(
                final String buildNumber) {
            buildNumber_ = buildNumber;
            return this;
        }

        public Builder setBuildTimestamp(
                final String buildTimestamp) {
            buildTimestamp_ = buildTimestamp;
            return this;
        }

        public Builder setStarted(
                final String started) {
            started_ = started;
            return this;
        }

        public Builder setUptime(
                final String uptime) {
            uptime_ = uptime;
            return this;
        }

        public Builder setImapListeners(
                final List<String> imapListeners) {
            imapListeners_ = imapListeners;
            return this;
        }

        public Builder setImapsListeners(
                final List<String> imapsListeners) {
            imapsListeners_ = imapsListeners;
            return this;
        }

        public Builder setStartTls(
                final boolean startTls) {
            startTls_ = startTls;
            return this;
        }

        public Builder setRequireSsl(
                final boolean requireSsl) {
            requireSsl_ = requireSsl;
            return this;
        }

        public Builder setConnections(
                final long connections) {
            connections_ = connections;
            return this;
        }

        public Builder setSmtpListeners(
                final List<String> smtpListeners) {
            smtpListeners_ = smtpListeners;
            return this;
        }

        public Builder setSmtpsListeners(
                final List<String> smtpsListeners) {
            smtpsListeners_ = smtpsListeners;
            return this;
        }

        public Builder setSmtpStartTls(
                final boolean smtpStartTls) {
            smtpStartTls_ = smtpStartTls;
            return this;
        }

        public Builder setUsers(
                final int users) {
            users_ = users;
            return this;
        }

        public Builder setAdmins(
                final int admins) {
            admins_ = admins;
            return this;
        }

        public Builder setMailboxBackend(
                final String mailboxBackend) {
            mailboxBackend_ = mailboxBackend;
            return this;
        }

        public Builder setJavaVersion(
                final String javaVersion) {
            javaVersion_ = javaVersion;
            return this;
        }

        public Builder setOperatingSystem(
                final String operatingSystem) {
            operatingSystem_ = operatingSystem;
            return this;
        }

        public Builder setHeapUsed(
                final String heapUsed) {
            heapUsed_ = heapUsed;
            return this;
        }

        public Builder setHeapMax(
                final String heapMax) {
            heapMax_ = heapMax;
            return this;
        }

        public ServerView build() {
            return new ServerView(
                    serverName_,
                    version_,
                    buildNumber_,
                    buildTimestamp_,
                    started_,
                    uptime_,
                    imapListeners_,
                    imapsListeners_,
                    startTls_,
                    requireSsl_,
                    connections_,
                    smtpListeners_,
                    smtpsListeners_,
                    smtpStartTls_,
                    users_,
                    admins_,
                    mailboxBackend_,
                    javaVersion_,
                    operatingSystem_,
                    heapUsed_,
                    heapMax_);
        }

    }

}
