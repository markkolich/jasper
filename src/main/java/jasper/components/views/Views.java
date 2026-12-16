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

import com.codahale.metrics.Counter;
import com.codahale.metrics.Gauge;
import com.codahale.metrics.Histogram;
import com.codahale.metrics.Meter;
import com.codahale.metrics.Metric;
import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.Snapshot;
import com.codahale.metrics.Timer;
import com.google.common.collect.ImmutableList;
import com.google.common.net.HostAndPort;
import com.kolich.buildversion.BuildVersion;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.agent.AgentRegistry;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesImapServer;
import jasper.components.metrics.JasperMetrics;
import jasper.components.smtp.JamesSmtpServer;
import jasper.components.smtp.SmtpConfig;
import jasper.components.users.UserAccountManager;
import jasper.entities.users.QuotaUsage;
import jasper.entities.users.User;
import jasper.util.Formatting;
import org.apache.james.core.ConnectionDescription;

import javax.annotation.Nullable;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ClassLoadingMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Builds what each Remote Manager page shows, {@link View}'s records, from the server's state.
 * The admin API serves them as JSON and the Vue front end draws them.
 */
@Component
public final class Views {

    private static final long BYTES_PER_MEGABYTE = 1024L * 1024L;

    private static final String UNLIMITED = "Unlimited";

    private static final double NANOS_PER_MILLI = 1_000_000.0;

    private final ImapConfig imapConfig_;
    private final SmtpConfig smtpConfig_;
    private final JamesImapServer imapServer_;
    private final JamesSmtpServer smtpServer_;
    private final UserAccountManager userAccountManager_;
    private final AgentRegistry agentRegistry_;
    private final JasperMetrics jasperMetrics_;

    @Injectable
    public Views(
            final ImapConfig imapConfig,
            final SmtpConfig smtpConfig,
            final JamesImapServer imapServer,
            final JamesSmtpServer smtpServer,
            final UserAccountManager userAccountManager,
            final AgentRegistry agentRegistry,
            final JasperMetrics jasperMetrics) {
        imapConfig_ = imapConfig;
        smtpConfig_ = smtpConfig;
        imapServer_ = imapServer;
        smtpServer_ = smtpServer;
        userAccountManager_ = userAccountManager;
        agentRegistry_ = agentRegistry;
        jasperMetrics_ = jasperMetrics;
    }

    public View.Server server() {
        final BuildVersion buildVersion = BuildVersion.getInstance();
        final RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        final MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        final List<User> users = userAccountManager_.getUsers();

        return new View.Server(
                imapConfig_.getHelloName(),
                buildVersion.getVersion(),
                buildVersion.getBuildNumber(),
                buildVersion.getTimestamp(),
                Formatting.timestamp(Instant.ofEpochMilli(runtime.getStartTime())),
                Formatting.duration(Duration.ofMillis(runtime.getUptime())),
                toStrings(imapServer_.getListenAddresses()),
                toStrings(imapServer_.getImapsListenAddresses()),
                imapServer_.isStartTlsSupported(),
                imapConfig_.isSslRequired(),
                imapServer_.getConnectionCount(),
                toStrings(smtpServer_.getListenAddresses()),
                toStrings(smtpServer_.getSmtpsListenAddresses()),
                smtpServer_.isStartTlsSupported(),
                users.size(),
                (int) users.stream().filter(User::admin).count(),
                "In-memory (mail and user changes are lost on restart)",
                System.getProperty("java.runtime.version", System.getProperty("java.version")),
                String.format(Locale.US, "%s %s (%s)", System.getProperty("os.name"),
                        System.getProperty("os.version"), System.getProperty("os.arch")),
                Formatting.bytes(heap.getUsed()),
                Formatting.bytes(heap.getMax()));
    }

    public View.Users users() throws Exception {
        final String homeDomain = AgentRegistry.homeDomain(smtpConfig_, imapConfig_);
        final ImmutableList.Builder<View.UserRow> rows = ImmutableList.builder();
        for (final User user : userAccountManager_.getUsers()) {
            final QuotaUsage quota = userAccountManager_.getQuotaUsage(user);
            final List<ConnectionDescription> connections = userAccountManager_.getConnections(user);
            rows.add(new View.UserRow(
                    user.username(),
                    user.fullName(),
                    user.toUsername().hasDomainPart() ? user.username() : user.username() + "@" + homeDomain,
                    user.enabled(),
                    user.admin(),
                    Formatting.minute(userAccountManager_.getLastLogin(user)),
                    quota.messagesUsed(),
                    Formatting.bytes(quota.storageUsedBytes()),
                    (quota.storageLimitBytes() == null) ? UNLIMITED : Formatting.bytes(quota.storageLimitBytes()),
                    connections.size()));
        }

        final List<View.AgentRow> agents = agentRegistry_.getAgents().stream()
                .map(agent -> new View.AgentRow(agent.getName(), agent.getName() + "@" + homeDomain))
                .collect(ImmutableList.toImmutableList());
        return new View.Users(rows.build(), agents);
    }

    /**
     * One user's page, as the administrator {@code viewer} sees it.
     *
     * @throws jasper.exceptions.users.UserNotFoundException if there is no such user
     */
    public View.User user(
            final String username,
            final String viewer) throws Exception {
        final User user = userAccountManager_.getUser(username);
        final String name = user.username();

        return new View.User(
                name,
                user.fullName(),
                user.enabled(),
                user.admin(),
                name.equals(viewer),
                Formatting.timestamp(user.createdAt()),
                Formatting.timestamp(userAccountManager_.getLastLogin(user)),
                toQuota(userAccountManager_.getQuotaUsage(user)),
                userAccountManager_.getMailboxes(user),
                userAccountManager_.getConnections(user).stream()
                        .map(Views::toSession)
                        .collect(ImmutableList.toImmutableList()));
    }

    public View.Diagnostics diagnostics() throws Exception {
        return new View.Diagnostics(diagnosticsServer(), diagnosticsMail(), diagnosticsJvm(), metrics());
    }

    private static List<String> toStrings(
            final List<InetSocketAddress> addresses) {
        return addresses.stream()
                // "[::1]:993" for IPv6, where "host:port" would be ambiguous.
                .map(address -> HostAndPort.fromParts(address.getHostString(), address.getPort()).toString())
                .collect(ImmutableList.toImmutableList());
    }

    private static View.Quota toQuota(
            final QuotaUsage quota) {
        final Long storageLimit = quota.storageLimitBytes();
        final Long messagesLimit = quota.messagesLimit();

        return new View.Quota(
                Formatting.bytes(quota.storageUsedBytes()),
                (storageLimit == null) ? UNLIMITED : Formatting.bytes(storageLimit),
                percent(quota.storageUsedBytes(), storageLimit),
                (storageLimit == null) ? null : storageLimit / BYTES_PER_MEGABYTE,
                quota.messagesUsed(),
                (messagesLimit == null) ? UNLIMITED : String.valueOf(messagesLimit),
                percent(quota.messagesUsed(), messagesLimit),
                messagesLimit);
    }

    private static int percent(
            final long used,
            @Nullable final Long limit) {
        if (limit == null) {
            return -1;
        } else if (limit == 0) {
            return 100;
        }

        return (int) Math.min(100, used * 100 / limit);
    }

    private static View.Session toSession(
            final ConnectionDescription connection) {
        // The endpoint is the listener's JMX name; see JamesImapServer.
        final String listener = connection.endpoint().endsWith("-ssl") ? "IMAPS (implicit TLS)" : "IMAP";
        return new View.Session(
                connection.remoteAddress().orElse("unknown"),
                listener,
                Formatting.timestamp(connection.connectionDate().orElse(null)),
                connection.isEncrypted());
    }

    private List<View.Row> diagnosticsServer() {
        final BuildVersion build = BuildVersion.getInstance();
        final String agents = agentRegistry_.getAgents().stream()
                .map(agent -> agent.getName() + "@")
                .collect(Collectors.joining(", "));
        final String tls;
        if (!imapConfig_.isTlsEnabled()) {
            tls = "Off";
        } else if (imapConfig_.isSslRequired()) {
            tls = "On, required before a password";
        } else {
            tls = "On, not required";
        }

        return ImmutableList.of(
                new View.Row("Version", build.getVersion() + " (build " + build.getBuildNumber() + ", built "
                        + build.getTimestamp() + ")"),
                new View.Row("Server name", imapConfig_.getHelloName()),
                new View.Row("Local domains", String.join(", ", smtpConfig_.getLocalDomains())),
                new View.Row("Mail agents", agents.isEmpty() ? "None" : agents + " at each local domain"),
                new View.Row("TLS", tls),
                new View.Row("Config file", System.getProperty("config.file", "None (built-in defaults)")),
                new View.Row("Working directory", System.getProperty("user.dir")),
                new View.Row("Process", String.valueOf(ProcessHandle.current().pid())));
    }

    private List<View.Row> diagnosticsMail() throws Exception {
        final List<User> users = userAccountManager_.getUsers();
        long mailboxes = 0L;
        long messages = 0L;
        long bytes = 0L;
        for (final User user : users) {
            final QuotaUsage usage = userAccountManager_.getQuotaUsage(user);
            messages += usage.messagesUsed();
            bytes += usage.storageUsedBytes();
            mailboxes += userAccountManager_.getMailboxes(user).size();
        }

        final long admins = users.stream().filter(User::admin).count();
        final long disabled = users.stream().filter(user -> !user.enabled()).count();

        return ImmutableList.of(
                new View.Row("Users", Formatting.count(users.size())
                        + " (" + Formatting.plural(admins, "administrator")
                        + ", " + Formatting.count(disabled) + " disabled)"),
                new View.Row("Mailboxes", Formatting.count(mailboxes)),
                new View.Row("Messages", Formatting.count(messages)),
                new View.Row("Storage", Formatting.bytes(bytes)),
                new View.Row("IMAP connections", Formatting.count(imapServer_.getConnectionCount())));
    }

    private static List<View.Row> diagnosticsJvm() {
        final RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        final MemoryUsage heap = memory.getHeapMemoryUsage();
        final MemoryUsage nonHeap = memory.getNonHeapMemoryUsage();
        final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        final ClassLoadingMXBean classes = ManagementFactory.getClassLoadingMXBean();
        final double load = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();

        final ImmutableList.Builder<View.Row> rows = ImmutableList.builder();
        rows.add(new View.Row("Java", System.getProperty("java.runtime.version", System.getProperty("java.version"))
                + " (" + System.getProperty("java.vendor") + ", " + System.getProperty("java.vm.name") + ")"));
        rows.add(new View.Row("Arguments", runtime.getInputArguments().isEmpty()
                ? "None" : String.join(" ", runtime.getInputArguments())));
        rows.add(new View.Row("CPUs", Runtime.getRuntime().availableProcessors()
                + ((load < 0) ? "" : String.format(Locale.US, ", load average %.2f", load))));
        rows.add(new View.Row("Heap", Formatting.bytes(heap.getUsed()) + " used, "
                + Formatting.bytes(heap.getCommitted()) + " committed, " + Formatting.bytes(heap.getMax()) + " max"));
        rows.add(new View.Row("Non-heap", Formatting.bytes(nonHeap.getUsed()) + " used"));
        for (final BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            rows.add(new View.Row("Buffers, " + pool.getName(), Formatting.count(pool.getCount()) + " using "
                    + Formatting.bytes(pool.getMemoryUsed())));
        }

        rows.add(new View.Row("Threads", Formatting.count(threads.getThreadCount())
                + " (" + Formatting.count(threads.getDaemonThreadCount()) + " daemon, peak "
                + Formatting.count(threads.getPeakThreadCount()) + ")"));
        rows.add(new View.Row("Classes", Formatting.count(classes.getLoadedClassCount()) + " loaded ("
                + Formatting.count(classes.getUnloadedClassCount()) + " unloaded)"));
        for (final GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            rows.add(new View.Row("Garbage collector, " + gc.getName(), Formatting.count(gc.getCollectionCount())
                    + " collections, " + Formatting.count(gc.getCollectionTime()) + " ms in all"));
        }

        return rows.build();
    }

    /**
     * Every metric in the registry, by name.
     */
    private List<View.Metric> metrics() {
        final MetricRegistry registry = jasperMetrics_.getRegistry();
        final ImmutableList.Builder<View.Metric> metrics = ImmutableList.builder();
        for (final String name : registry.getNames()) {
            final Metric metric = registry.getMetrics().get(name);
            if (metric != null) {
                metrics.add(toMetric(name, metric));
            }
        }

        return metrics.build();
    }

    private static View.Metric toMetric(
            final String name,
            final Metric metric) {
        if (metric instanceof Timer timer) {
            final Snapshot snapshot = timer.getSnapshot();
            return new View.Metric(name, "timer", timer.getCount(), "mean " + millis(snapshot.getMean())
                    + ", 99% under " + millis(snapshot.get99thPercentile()) + ", slowest " + millis(snapshot.getMax()));
        } else if (metric instanceof Meter meter) {
            return new View.Metric(name, "meter", meter.getCount(),
                    String.format(Locale.US, "%.2f a second over the last minute", meter.getOneMinuteRate()));
        } else if (metric instanceof Counter counter) {
            return new View.Metric(name, "counter", counter.getCount(), "");
        } else if (metric instanceof Histogram histogram) {
            final Snapshot snapshot = histogram.getSnapshot();
            return new View.Metric(name, "histogram", histogram.getCount(), String.format(Locale.US,
                    "mean %.1f, 99%% under %.1f, largest %d", snapshot.getMean(), snapshot.get99thPercentile(),
                    snapshot.getMax()));
        } else if (metric instanceof Gauge<?> gauge) {
            return new View.Metric(name, "gauge", null, gaugeValue(gauge));
        }

        final Class<?> type = metric.getClass();
        return new View.Metric(name, type.getSimpleName(), null, "");
    }

    private static String gaugeValue(
            final Gauge<?> gauge) {
        try {
            return String.valueOf(gauge.getValue());
        } catch (final RuntimeException e) {
            // A gauge reads live state, which can fail; the page shouldn't.
            return "Unavailable";
        }
    }

    private static String millis(
            final double nanos) {
        return String.format(Locale.US, "%.1f ms", nanos / NANOS_PER_MILLI);
    }

}
