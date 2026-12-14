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

package jasper.components.smtp;

import com.google.common.collect.ImmutableList;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import curacao.components.CuracaoComponent;
import jasper.components.agent.Agent;
import jasper.components.agent.AgentRegistry;
import jasper.components.delivery.MailDelivery;
import jasper.components.imap.ImapConfig;
import jasper.components.imap.JamesListenerConfiguration;
import jasper.components.imap.JamesListenerConfiguration.TlsMode;
import jasper.components.metrics.JasperMetrics;
import jasper.components.users.UserRepository;
import org.apache.james.filesystem.api.FileSystem;
import org.apache.james.protocols.smtp.hook.Hook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;

/**
 * Mail submission: the SMTP side a mail client needs to "send" a message, and a way for other
 * programs on the network (cron jobs, scripts, devices) to drop mail into a Jasper mailbox.
 *
 * <p>Anyone submitting mail logs in as a Jasper user first ({@link SubmissionAuthHook}). The
 * message is then delivered to the INBOX of each recipient who is a Jasper user, answered when
 * it is addressed to one of Jasper's own mail agents ({@link Agent}), and discarded for every other
 * recipient ({@link LocalDeliveryHook}): Jasper does not relay mail anywhere.
 *
 * <p>Runs one {@link SmtpSubmissionServer} per listener, like {@code JamesImapServer}: the
 * submission listener (plain text, plus STARTTLS when TLS is enabled) unless {@code bind} is
 * empty, and an implicit TLS listener when TLS is enabled and {@code smtps-bind} is non-empty.
 * Both start and stop with the Servlet context.
 */
@Component
public final class JamesSmtpServer implements CuracaoComponent {

    private static final Logger LOG = LoggerFactory.getLogger(JamesSmtpServer.class);

    /**
     * Unique per listener; these match the names in JAMES's stock {@code smtpserver.xml}.
     */
    private static final String JMX_NAME = SmtpSubmissionServer.DEFAULT_JMX_NAME;
    private static final String SMTPS_JMX_NAME = JMX_NAME + "-ssl";

    private final Optional<SmtpSubmissionServer> smtpServer_;
    private final Optional<SmtpSubmissionServer> smtpsServer_;

    @Injectable
    public JamesSmtpServer(
            final ImapConfig imapConfig,
            final SmtpConfig smtpConfig,
            final UserRepository userRepository,
            final MailDelivery mailDelivery,
            final AgentRegistry agentRegistry,
            final JasperMetrics jasperMetrics) throws Exception {
        final LocalAddresses localAddresses = new LocalAddresses(userRepository, smtpConfig.getLocalDomains());
        final List<Hook> hooks = ImmutableList.of(
                new SubmissionAuthHook(userRepository, imapConfig.isSslRequired()),
                new LocalDeliveryHook(localAddresses, mailDelivery, agentRegistry.getAgents()));
        final FileSystem fileSystem = JamesListenerConfiguration.newFileSystem();

        final TlsMode submissionTlsMode = imapConfig.isTlsEnabled() ? TlsMode.STARTTLS : TlsMode.NONE;
        smtpServer_ = smtpConfig.getBindAddresses().isEmpty()
                ? Optional.empty()
                : Optional.of(buildServer(imapConfig, jasperMetrics, hooks, fileSystem, JMX_NAME,
                        smtpConfig.getBindAddresses(), submissionTlsMode));

        smtpsServer_ = (!imapConfig.isTlsEnabled() || smtpConfig.getSmtpsBindAddresses().isEmpty())
                ? Optional.empty()
                : Optional.of(buildServer(imapConfig, jasperMetrics, hooks, fileSystem, SMTPS_JMX_NAME,
                        smtpConfig.getSmtpsBindAddresses(), TlsMode.IMPLICIT));
    }

    @Override
    public void initialize() throws Exception {
        if (smtpServer_.isPresent()) {
            smtpServer_.get().init();
            LOG.info("SMTP submission server listening on: {} (STARTTLS: {})",
                    smtpServer_.get().getListenAddresses(), smtpServer_.get().getStartTLSSupported());
        }

        if (smtpsServer_.isPresent()) {
            smtpsServer_.get().init();
            LOG.info("SMTP submission (implicit TLS) server listening on: {}",
                    smtpsServer_.get().getListenAddresses());
        }
    }

    @Override
    public void destroy() throws Exception {
        LOG.info("Stopping SMTP submission server.");
        getServers().forEach(SmtpSubmissionServer::destroy);
    }

    /**
     * Re-reads the TLS keystore / PEM files from disk; new connections use the new certificate.
     */
    public void reloadTlsCertificates() throws Exception {
        for (final SmtpSubmissionServer server : getServers()) {
            server.reloadSSLCertificate();
        }
    }

    public List<InetSocketAddress> getListenAddresses() {
        return smtpServer_.map(SmtpSubmissionServer::getListenAddresses).orElse(ImmutableList.of());
    }

    public List<InetSocketAddress> getSmtpsListenAddresses() {
        return smtpsServer_.map(SmtpSubmissionServer::getListenAddresses).orElse(ImmutableList.of());
    }

    public boolean isStartTlsSupported() {
        return smtpServer_.map(SmtpSubmissionServer::getStartTLSSupported).orElse(false);
    }

    private static SmtpSubmissionServer buildServer(
            final ImapConfig imapConfig,
            final JasperMetrics jasperMetrics,
            final List<Hook> hooks,
            final FileSystem fileSystem,
            final String jmxName,
            final List<String> bindAddresses,
            final TlsMode tlsMode) throws Exception {
        final SmtpSubmissionServer server = new SmtpSubmissionServer(jasperMetrics.getMetricFactory(),
                MailDelivery.MAX_MESSAGE_SIZE_BYTES, imapConfig.isSslRequired(), hooks);
        server.setFileSystem(fileSystem);
        server.configure(JamesListenerConfiguration.of(imapConfig, jmxName, bindAddresses, tlsMode));

        return server;
    }

    private List<SmtpSubmissionServer> getServers() {
        final ImmutableList.Builder<SmtpSubmissionServer> servers = ImmutableList.builder();
        smtpServer_.ifPresent(servers::add);
        smtpsServer_.ifPresent(servers::add);

        return servers.build();
    }

}
