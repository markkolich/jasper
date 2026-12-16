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
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import jakarta.mail.Flags;
import jasper.components.agent.Agent;
import jasper.components.delivery.MailDelivery;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.delivery.DeliveryTarget;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;
import org.apache.james.mailbox.exception.MailboxException;
import org.apache.james.protocols.smtp.MailEnvelope;
import org.apache.james.protocols.smtp.SMTPRetCode;
import org.apache.james.protocols.smtp.SMTPSession;
import org.apache.james.protocols.smtp.hook.HookResult;
import org.apache.james.protocols.smtp.hook.HookReturnCode;
import org.apache.james.protocols.smtp.hook.MessageHook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What happens to a submitted message once the client has sent all of it: it is delivered to
 * the INBOX of every recipient who is a Jasper user ({@link LocalAddresses}), handed to each
 * {@link Agent} it is addressed to (the agent's name at a local domain), and silently dropped for
 * everyone else. Jasper has no way to send mail onwards, so the client is told the
 * message was accepted either way; the log is the only record of what was discarded. JAMES reads
 * an address with no domain as {@code @localhost}.
 */
public final class LocalDeliveryHook implements MessageHook {

    private static final Logger LOG = LoggerFactory.getLogger(LocalDeliveryHook.class);

    private static final HookResult ACCEPTED = HookResult.builder()
            .hookReturnCode(HookReturnCode.ok())
            .smtpReturnCode(SMTPRetCode.MAIL_OK)
            .smtpDescription("2.6.0 Message accepted")
            .build();

    private static final HookResult OVER_QUOTA = HookResult.builder()
            .hookReturnCode(HookReturnCode.deny())
            .smtpReturnCode(SMTPRetCode.QUOTA_EXCEEDED)
            .smtpDescription("5.2.2 Mailbox full")
            .build();

    private static final HookResult DELIVERY_FAILED = HookResult.builder()
            .hookReturnCode(HookReturnCode.denySoft())
            .smtpReturnCode(SMTPRetCode.LOCAL_ERROR)
            .smtpDescription("4.3.0 Failed to deliver the message; try again later")
            .build();

    private final LocalAddresses localAddresses_;
    private final MailDelivery mailDelivery_;

    /**
     * By name.
     */
    private final Map<String, Agent> agents_;

    public LocalDeliveryHook(
            final LocalAddresses localAddresses,
            final MailDelivery mailDelivery,
            final List<Agent> agents) {
        localAddresses_ = localAddresses;
        mailDelivery_ = mailDelivery;
        agents_ = Maps.uniqueIndex(agents, Agent::getName);
    }

    @Override
    public HookResult onMessage(
            final SMTPSession session,
            final MailEnvelope mail) {
        // Over the size limit: JAMES stopped keeping the message part way through, and its own
        // size check (which runs before this hook) answers 552. Never deliver what is left.
        if (session.messageFailed()) {
            return HookResult.DECLINED;
        }

        final Set<String> localUsers = Sets.newLinkedHashSet();
        final List<String> discarded = Lists.newArrayList();
        // Each agent once, with the first of its addresses.
        final Map<Agent, MailAddress> agents = Maps.newLinkedHashMap();
        for (final MailAddress recipient : mail.getRecipients()) {
            final Optional<Agent> agent = toAgent(recipient);
            if (agent.isPresent()) {
                agents.putIfAbsent(agent.get(), recipient);
                continue;
            }

            final Optional<Username> user = localAddresses_.toUser(recipient);
            if (user.isPresent()) {
                localUsers.add(user.get().asString());
            } else {
                discarded.add(recipient.asString());
            }
        }

        // Always set: MAIL FROM is refused until the client has logged in.
        final String submitter = session.getUsername().asString();
        final String sender = mail.getMaybeSender().asPrettyString();
        if (!discarded.isEmpty()) {
            LOG.info("Discarded mail submitted by {} from {} to {} ({} bytes): not Jasper users.",
                    submitter, sender, discarded, mail.getSize());
        }

        if (localUsers.isEmpty() && agents.isEmpty()) {
            return ACCEPTED;
        }

        final byte[] message;
        try (InputStream in = mail.getMessageInputStream()) {
            message = in.readAllBytes();
        } catch (final IOException e) {
            LOG.error("Failed to read mail submitted by {} from {}.", submitter, sender, e);
            return DELIVERY_FAILED;
        }

        final HookResult result = localUsers.isEmpty()
                ? ACCEPTED
                : deliver(message, localUsers, submitter, sender);
        // Only once the message is accepted: a client told to try again would get a second reply.
        if (ACCEPTED.equals(result)) {
            agents.forEach((agent, address) -> {
                try {
                    agent.onMessage(session.getUsername(), address, message);
                } catch (final Exception e) {
                    LOG.error("Agent '{}' failed on mail submitted by {} from {}.", agent.getName(), submitter,
                            sender, e);
                }
            });
        }

        return result;
    }

    /**
     * The agent a recipient address belongs to: an agent's name at one of the local domains.
     */
    private Optional<Agent> toAgent(
            final MailAddress recipient) {
        if (!localAddresses_.isLocalDomain(recipient.getDomain())) {
            return Optional.empty();
        }

        final String localPart = recipient.getLocalPart();
        return Optional.ofNullable(agents_.get(localPart.toLowerCase(Locale.ROOT)));
    }

    private HookResult deliver(
            final byte[] message,
            final Set<String> localUsers,
            final String submitter,
            final String sender) {
        final List<DeliveryResult> results;
        try {
            results = mailDelivery_.deliver(message, new Flags(), localUsers.stream()
                    .map(user -> new DeliveryTarget(user, null))
                    .collect(ImmutableList.toImmutableList()));
        } catch (final MailboxException | RuntimeException e) {
            LOG.error("Failed to deliver mail submitted by {} from {} to {}.",
                    submitter, sender, localUsers, e);
            return DELIVERY_FAILED;
        }

        // SMTP has one reply for the whole message, not one per recipient: report a full
        // mailbox only when the message reached nobody. "Full" because over quota is the only
        // failure MailDelivery reports per target; anything else it throws, handled above.
        final List<DeliveryResult> failed = results.stream()
                .filter(result -> !result.delivered())
                .collect(ImmutableList.toImmutableList());
        failed.forEach(result -> LOG.warn("Failed to deliver mail from {} to {}: {}",
                sender, result.user(), result.error()));
        if (failed.size() == results.size()) {
            return OVER_QUOTA;
        }

        final List<String> delivered = results.stream()
                .filter(DeliveryResult::delivered)
                .map(DeliveryResult::user)
                .collect(ImmutableList.toImmutableList());
        LOG.info("Delivered mail submitted by {} from {} to {} ({} bytes).",
                submitter, sender, delivered, message.length);

        return ACCEPTED;
    }

}
