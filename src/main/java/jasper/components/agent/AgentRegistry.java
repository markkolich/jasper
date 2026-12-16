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

package jasper.components.agent;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Maps;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.components.imap.ImapConfig;
import jasper.components.smtp.LocalAddresses;
import jasper.components.smtp.SmtpConfig;
import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import jasper.exceptions.JasperException;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every {@link Agent} Jasper has; a new agent is added to the list in the constructor. Each agent's name is
 * reserved: a user named after an agent, on its own or at one of the local domains
 * ({@code jasper}, {@code jasper@localhost}), stops the server from starting when it is in
 * {@code jasper.users}, and can't be created in Remote Manager. The same name at any other
 * domain is an ordinary username.
 */
@Component
public final class AgentRegistry {

    private final LocalAddresses localAddresses_;

    private final Map<String, Agent> agents_;

    @Injectable
    public AgentRegistry(
            final UserRepository userRepository,
            final SmtpConfig smtpConfig,
            final ImapConfig imapConfig,
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery) {
        this(userRepository, new LocalAddresses(userRepository, smtpConfig.getLocalDomains()),
                messageComposer, mailDelivery, homeDomain(smtpConfig, imapConfig));
    }

    private AgentRegistry(
            final UserRepository userRepository,
            final LocalAddresses localAddresses,
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery,
            final String homeDomain) {
        // This is where to add another agent.
        this(userRepository, localAddresses, ImmutableList.of(
                new JasperAgent(messageComposer, mailDelivery, homeDomain)));
    }

    /* package */ AgentRegistry(
            final UserRepository userRepository,
            final LocalAddresses localAddresses,
            final List<Agent> agents) {
        localAddresses_ = localAddresses;
        agents_ = index(agents);

        for (final User user : userRepository.getUsers()) {
            if (isReserved(user.toUsername())) {
                throw new JasperException("'" + user.username() + "' in 'jasper.users' is the address of one of "
                        + "Jasper's own mail agents, which are built in; give that user another username.");
            }
        }
    }

    /**
     * The domain Jasper's agents are shown at, and write from when they start a conversation: the
     * first local domain, or the server's name when there is none.
     */
    public static String homeDomain(
            final SmtpConfig smtpConfig,
            final ImapConfig imapConfig) {
        return smtpConfig.getLocalDomains().stream().findFirst().orElse(imapConfig.getHelloName());
    }

    /**
     * Jasper's own agent, for what it does besides answering mail (a test message, say).
     */
    public JasperAgent getJasperAgent() {
        return agents_.values().stream()
                .filter(JasperAgent.class::isInstance)
                .map(JasperAgent.class::cast)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Jasper's own agent isn't registered."));
    }

    /**
     * The agents, to register with {@code LocalDeliveryHook}.
     */
    public List<Agent> getAgents() {
        return ImmutableList.copyOf(agents_.values());
    }

    /**
     * Whether a username is an agent's: its name alone, or at one of the local domains.
     */
    public boolean isReserved(
            final Username username) {
        final String localPart = username.getLocalPart();
        return agents_.containsKey(localPart.toLowerCase(Locale.ROOT))
                && username.getDomainPart().map(localAddresses_::isLocalDomain).orElse(true);
    }

    /**
     * The agents by name. Fails, and so stops the server from starting, for a name that can't be
     * looked up (not lower case, or not something that can come before an {@code @}) and for
     * two agents of one name.
     */
    private static Map<String, Agent> index(
            final List<Agent> agents) {
        for (final Agent agent : agents) {
            final String name = agent.getName();
            if (!isAddressable(name)) {
                throw new JasperException("Agent " + agent.getClass().getName() + " has the name '" + name
                        + "'; an agent's name must be lower case and fit before the @ of an address.");
            }
        }

        return Maps.uniqueIndex(agents, Agent::getName);
    }

    private static boolean isAddressable(
            final String name) {
        try {
            return !name.contains("@") && Username.of(name).asString().equals(name)
                    && new MailAddress(name + "@localhost").getLocalPart().equals(name);
        } catch (final Exception e) {
            // Neither a username nor a local part.
            return false;
        }
    }

}
