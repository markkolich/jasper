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

package jasper.components.imap;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import curacao.components.CuracaoComponent;
import jasper.components.imap.JamesListenerConfiguration.TlsMode;
import jasper.components.mailbox.MailboxBackend;
import jasper.components.metrics.JasperMetrics;
import org.apache.commons.configuration2.BaseHierarchicalConfiguration;
import org.apache.james.core.ConnectionDescription;
import org.apache.james.core.Username;
import org.apache.james.filesystem.api.FileSystem;
import org.apache.james.imap.api.process.ImapProcessor;
import org.apache.james.imap.encode.main.DefaultImapEncoderFactory;
import org.apache.james.imap.main.DefaultImapDecoderFactory;
import org.apache.james.imap.message.request.ListRequest;
import org.apache.james.imap.message.response.UnpooledStatusResponseFactory;
import org.apache.james.imap.processor.main.DefaultImapProcessorFactory;
import org.apache.james.imapserver.netty.IMAPServer;
import org.apache.james.imapserver.netty.ImapMetrics;
import org.apache.james.metrics.api.MetricFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;

/**
 * The IMAP server itself: JAMES's Netty based {@link IMAPServer}, assembled from three parts.
 *
 * <ol>
 *   <li>a <b>decoder</b> that turns bytes on the wire into IMAP request objects,</li>
 *   <li>a chain of <b>processors</b>, one per IMAP command, that execute requests against
 *   the {@link org.apache.james.mailbox.MailboxManager}, and</li>
 *   <li>an <b>encoder</b> that turns responses back into bytes.</li>
 * </ol>
 *
 * <p>Runs one {@link IMAPServer} per listener: always the standard listener (plain text, plus
 * STARTTLS when TLS is enabled), and an implicit TLS ("IMAPS") listener when TLS is enabled
 * and {@code imaps-bind} is non-empty. Both share the same decoder, encoder and processors, as
 * JAMES's own {@code IMAPServerFactory} does.
 *
 * <p>Built when Curacao boots, listening once {@link #initialize()} is called, and shut down
 * with the Servlet context in {@link #destroy()}.
 */
@Component
public final class JamesImapServer implements CuracaoComponent {

    private static final Logger LOG = LoggerFactory.getLogger(JamesImapServer.class);

    /**
     * Each listener registers a JMX MBean (and names its threads) after its "jmxName", so the
     * names must be unique. These match the names in JAMES's stock {@code imapserver.xml}.
     */
    private static final String JMX_NAME = "imapserver";
    private static final String IMAPS_JMX_NAME = "imapserver-ssl";

    private final IMAPServer imapServer_;
    private final Optional<IMAPServer> imapsServer_;

    @Injectable
    public JamesImapServer(
            final ImapConfig imapConfig,
            final MailboxBackend mailboxBackend,
            final SpecialUseMailboxTyper mailboxTyper,
            final JasperMetrics jasperMetrics) throws Exception {
        final MetricFactory metricFactory = jasperMetrics.getMetricFactory();

        // JAMES's stock processors, using our config driven special-use typer (which also
        // drives XLIST and LIST ... RETURN (SPECIAL-USE)) ...
        final ImapProcessor defaultProcessor = DefaultImapProcessorFactory.createXListSupportingProcessor(
                mailboxBackend.getMailboxManager(),
                mailboxBackend.getEventBus(),
                mailboxBackend.getSubscriptionManager(),
                mailboxTyper,
                mailboxBackend.getQuotaManager(),
                mailboxBackend.getQuotaRootResolver(),
                metricFactory);
        // ... except LIST, which always includes special-use attributes.
        final ImapProcessor listProcessor = new SpecialUseListProcessor(
                mailboxBackend.getMailboxManager(),
                new UnpooledStatusResponseFactory(),
                metricFactory,
                mailboxBackend.getSubscriptionManager(),
                mailboxTyper);
        final ImapProcessor processor = new OverridingImapProcessor(defaultProcessor,
                ImmutableMap.of(ListRequest.class, listProcessor));

        final FileSystem fileSystem = JamesListenerConfiguration.newFileSystem();

        final TlsMode standardTlsMode = imapConfig.isTlsEnabled() ? TlsMode.STARTTLS : TlsMode.NONE;
        imapServer_ = buildServer(processor, jasperMetrics, fileSystem,
                toJamesConfiguration(imapConfig, JMX_NAME, imapConfig.getBindAddresses(), standardTlsMode));

        if (imapConfig.isTlsEnabled() && !imapConfig.getImapsBindAddresses().isEmpty()) {
            imapsServer_ = Optional.of(buildServer(processor, jasperMetrics, fileSystem,
                    toJamesConfiguration(imapConfig, IMAPS_JMX_NAME, imapConfig.getImapsBindAddresses(),
                            TlsMode.IMPLICIT)));
        } else {
            imapsServer_ = Optional.empty();
        }
    }

    @Override
    public void initialize() throws Exception {
        imapServer_.init();
        LOG.info("IMAP server listening on: {} (STARTTLS: {})", imapServer_.getListenAddresses(),
                imapServer_.getStartTLSSupported());

        if (imapsServer_.isPresent()) {
            imapsServer_.get().init();
            LOG.info("IMAPS (implicit TLS) server listening on: {}", imapsServer_.get().getListenAddresses());
        }
    }

    @Override
    public void destroy() throws Exception {
        LOG.info("Stopping IMAP server.");
        imapsServer_.ifPresent(IMAPServer::destroy);
        imapServer_.destroy();
    }

    /**
     * Re-reads the TLS keystore / PEM files from disk without dropping existing connections;
     * new connections use the new certificate. For when a certificate is renewed.
     */
    public void reloadTlsCertificates() throws Exception {
        for (final IMAPServer server : getServers()) {
            server.reloadSSLCertificate();
        }

        LOG.info("Reloaded TLS certificates.");
    }

    public List<InetSocketAddress> getListenAddresses() {
        return imapServer_.getListenAddresses();
    }

    public List<InetSocketAddress> getImapsListenAddresses() {
        return imapsServer_.map(IMAPServer::getListenAddresses).orElse(ImmutableList.of());
    }

    public boolean isStartTlsSupported() {
        return imapServer_.getStartTLSSupported();
    }

    public long getConnectionCount() {
        return getServers().stream()
                .mapToLong(server -> server.describeConnections().count())
                .sum();
    }

    /**
     * Open IMAP connections for one user, across all listeners.
     */
    public List<ConnectionDescription> getConnections(
            final Username username) {
        return getServers().stream()
                .flatMap(IMAPServer::describeConnections)
                .filter(connection -> connection.username().filter(username::equals).isPresent())
                .collect(ImmutableList.toImmutableList());
    }

    /**
     * Closes every open IMAP connection for the user, e.g. after their password changes or
     * their account is disabled. Clients will have to log in again.
     */
    public void disconnect(
            final Username username) {
        getServers().forEach(server -> server.disconnect(username::equals));
        LOG.info("Disconnected IMAP sessions for user: {}", username);
    }

    private static IMAPServer buildServer(
            final ImapProcessor processor,
            final JasperMetrics jasperMetrics,
            final FileSystem fileSystem,
            final BaseHierarchicalConfiguration config) throws Exception {
        final IMAPServer server = new IMAPServer(
                new DefaultImapDecoderFactory().buildImapDecoder(),
                new DefaultImapEncoderFactory().buildImapEncoder(),
                processor,
                new ImapMetrics(jasperMetrics.getMetricFactory()),
                jasperMetrics.getGaugeRegistry(),
                ImmutableSet.of());
        server.setFileSystem(fileSystem);
        server.configure(config);

        return server;
    }

    /**
     * The settings every listener shares, plus the IMAP specific login rules.
     */
    private static BaseHierarchicalConfiguration toJamesConfiguration(
            final ImapConfig imapConfig,
            final String jmxName,
            final List<String> bindAddresses,
            final TlsMode tlsMode) {
        final BaseHierarchicalConfiguration config =
                JamesListenerConfiguration.of(imapConfig, jmxName, bindAddresses, tlsMode);
        config.addProperty("auth.requireSSL", imapConfig.isSslRequired());
        config.addProperty("auth.plainAuthEnabled", true);

        return config;
    }

    private List<IMAPServer> getServers() {
        final ImmutableList.Builder<IMAPServer> servers = ImmutableList.<IMAPServer>builder()
                .add(imapServer_);
        imapsServer_.ifPresent(servers::add);

        return servers.build();
    }

}
