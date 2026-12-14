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
import io.netty.channel.ChannelInboundHandlerAdapter;
import jasper.util.JasperVersion;
import org.apache.james.metrics.api.MetricFactory;
import org.apache.james.protocols.api.Protocol;
import org.apache.james.protocols.lib.netty.AbstractConfigurableAsyncServer;
import org.apache.james.protocols.netty.AbstractChannelPipelineFactory;
import org.apache.james.protocols.netty.AllButStartTlsLineChannelHandlerFactory;
import org.apache.james.protocols.netty.BasicChannelInboundHandler;
import org.apache.james.protocols.netty.ChannelHandlerFactory;
import org.apache.james.protocols.smtp.SMTPConfigurationImpl;
import org.apache.james.protocols.smtp.SMTPProtocol;
import org.apache.james.protocols.smtp.SMTPProtocolHandlerChain;
import org.apache.james.protocols.smtp.core.SMTPMDCContextFactory;
import org.apache.james.protocols.smtp.hook.Hook;

import java.util.List;

/**
 * One SMTP listener: JAMES's stock SMTP command handlers (EHLO, STARTTLS, AUTH, MAIL, RCPT,
 * DATA, ...) with our hooks plugged in to decide who may send and what happens to a message.
 *
 * <p>JAMES's own {@code SMTPServer} is built for a full mail server: it loads its handlers by
 * class name through a Guice backed loader, and expects a DNS service, a mail queue and a
 * domain list. This is the same Netty plumbing ({@link AbstractConfigurableAsyncServer}, which
 * JAMES's {@code IMAPServer} also extends, so binding and TLS are configured identically) over
 * the small {@code protocols-smtp} library instead.
 */
// JAMES's base class returns a raw pipeline factory type, which javac reports against subclasses.
@SuppressWarnings("unchecked")
public final class SmtpSubmissionServer extends AbstractConfigurableAsyncServer {

    private static final int DEFAULT_PORT = 587;

    /**
     * Names the listener's threads. As in JAMES's stock {@code smtpserver.xml}.
     */
    /* package */ static final String DEFAULT_JMX_NAME = "smtpserver";

    private static final String STARTTLS_COMMAND = "starttls";

    private final MetricFactory metricFactory_;

    private final long maxMessageSizeBytes_;
    private final boolean sslRequired_;

    private final List<Hook> hooks_;

    private Protocol protocol_;

    /**
     * A listener that still needs its file system and configuration before {@code init()}.
     *
     * <p>{@code sslRequired}: when true, {@code AUTH} isn't offered until the connection is
     * encrypted.
     */
    public SmtpSubmissionServer(
            final MetricFactory metricFactory,
            final long maxMessageSizeBytes,
            final boolean sslRequired,
            final List<Hook> hooks) {
        metricFactory_ = metricFactory;
        maxMessageSizeBytes_ = maxMessageSizeBytes;
        sslRequired_ = sslRequired;
        hooks_ = ImmutableList.copyOf(hooks);
    }

    /**
     * Called by {@code init()}, once the hello name is known from the configuration.
     */
    @Override
    protected void preInit() throws Exception {
        final String helloName = getHelloName();
        final SMTPConfigurationImpl configuration = new SMTPConfigurationImpl() {
            @Override
            public String getHelloName() {
                return helloName;
            }

            @Override
            public long getMaxMessageSize() {
                return maxMessageSizeBytes_;
            }

            /**
             * In the {@code Received:} header of every message: "by host (Jasper 0.1, build
             * 0bc0a3b) with ESMTPSA". Only someone with a mailbox reads that.
             */
            @Override
            public String getSoftwareName() {
                return JasperVersion.describe();
            }

            /**
             * Fixed, without the build: the greeting goes to anyone who connects, logged in or
             * not, and the build would tell them which fixes this server is missing.
             */
            @Override
            public String getGreeting() {
                return helloName + " ESMTP Jasper ready";
            }

            @Override
            public boolean isAuthAnnounced(
                    final String remoteIp,
                    final boolean tlsStarted) {
                return !sslRequired_ || tlsStarted;
            }
        };

        protocol_ = new SMTPProtocol(
                new SMTPProtocolHandlerChain(metricFactory_, hooks_.toArray(Hook[]::new)), configuration);
    }

    @Override
    protected ChannelInboundHandlerAdapter createCoreHandler() {
        // Called per connection, so a reloaded certificate applies to the next one.
        return new BasicChannelInboundHandler(new SMTPMDCContextFactory(), protocol_, getEncryption(),
                proxyRequired);
    }

    /**
     * Lines up to the usual length limit, refusing anything pipelined behind STARTTLS (which
     * would otherwise be read as if it had arrived encrypted).
     */
    @Override
    protected ChannelHandlerFactory createFrameHandlerFactory() {
        return new AllButStartTlsLineChannelHandlerFactory(STARTTLS_COMMAND,
                AbstractChannelPipelineFactory.MAX_LINE_LENGTH);
    }

    /**
     * JAMES registers every server as a JMX MBean, which needs a management interface named
     * after the class. Nothing here is managed over JMX, so skip it.
     */
    @Override
    protected void registerMBean() {
        // Deliberately empty.
    }

    @Override
    protected void unregisterMBean() {
        // Deliberately empty.
    }

    @Override
    protected int getDefaultPort() {
        return DEFAULT_PORT;
    }

    @Override
    protected String getDefaultJMXName() {
        return DEFAULT_JMX_NAME;
    }

    @Override
    public String getServiceType() {
        return "SMTP Service";
    }

}
