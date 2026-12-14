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
import com.google.common.collect.ImmutableMap;
import jakarta.mail.Flags;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.entities.api.request.v1.DeliverMessageRequest;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.delivery.DeliveryTarget;
import jasper.entities.users.User;
import org.apache.commons.lang3.StringUtils;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;
import org.apache.james.mime4j.dom.Message;
import org.apache.james.mime4j.message.DefaultMessageBuilder;
import org.apache.james.mime4j.message.DefaultMessageWriter;
import org.apache.james.mime4j.message.MessageImpl;
import org.apache.james.mime4j.stream.Field;
import org.apache.james.mime4j.stream.MimeConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Jasper's own mail agent, {@code jasper} at each local domain. For now it answers every message
 * sent to it with a hello, delivered straight to the INBOX of the user who sent it: the one the
 * SMTP client logged in as, whatever the message's {@code From} says (it is never sent over
 * SMTP). A message that was itself sent automatically (RFC 3834) is left unanswered, which keeps
 * it from answering another auto-responder for ever.
 *
 * <p>It can also start a conversation: {@link #sendTestMessage} writes to a user from
 * {@code jasper} at the home domain (the first local domain), and a reply to that is answered
 * like any other message.
 */
public final class JasperAgent implements Agent {

    private static final String NAME = "jasper";

    private static final Logger LOG = LoggerFactory.getLogger(JasperAgent.class);

    private static final String DISPLAY_NAME = "Jasper";

    private static final String REPLY_PREFIX = "Re: ";

    private static final String IN_REPLY_TO = "In-Reply-To";
    private static final String REFERENCES = "References";
    private static final String AUTO_SUBMITTED = "Auto-Submitted";
    private static final String NOT_AUTO_SUBMITTED = "no";
    private static final String AUTO_REPLIED = "auto-replied";
    private static final String AUTO_GENERATED = "auto-generated";

    private static final String TEST_SUBJECT = "Test message from Jasper";

    /**
     * How much of the sender's subject the reply repeats.
     */
    private static final int MAX_SUBJECT_LENGTH = 200;

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final MessageComposer messageComposer_;
    private final MailDelivery mailDelivery_;

    /**
     * The domain Jasper writes from when it starts a conversation itself.
     */
    private final String homeDomain_;

    public JasperAgent(
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery,
            final String homeDomain) {
        messageComposer_ = messageComposer;
        mailDelivery_ = mailDelivery;
        homeDomain_ = homeDomain;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public void onMessage(
            final Username submitter,
            final MailAddress address,
            final byte[] rawMessage) throws Exception {
        final Message message = parseHeaders(rawMessage);
        if (isAutomatic(message)) {
            LOG.info("Jasper got a message from {} and left it unanswered: it was sent automatically.",
                    submitter.asString());
            return;
        }

        final DeliveryResult result = deliver(toReply(message, submitter, address), submitter);
        if (result.delivered()) {
            LOG.info("Jasper replied to {}.", submitter.asString());
        } else {
            LOG.warn("Jasper failed to reply to {}: {}", submitter.asString(), result.error());
        }
    }

    /**
     * Puts a test message from Jasper in the user's INBOX, unread: proof that mail reaches them,
     * and something to reply to.
     *
     * <p>{@code requestedBy}: who asked for it, named in the message. Returns whether it was
     * delivered (a user over quota gets nothing).
     */
    public DeliveryResult sendTestMessage(
            final User user,
            final String requestedBy) throws Exception {
        final String greeting = (user.fullName() == null) ? "Hello!" : "Hello, " + user.fullName() + "!";
        final String text = greeting + "\n\n"
                + "This is a test message from Jasper, sent from Remote Manager by " + requestedBy + ". If you can "
                + "read it, mail reaches your inbox.\n\n"
                + "Reply to it and Jasper will answer.\n";
        final DeliverMessageRequest message = new DeliverMessageRequest(
                null,
                DISPLAY_NAME + " <" + NAME + "@" + homeDomain_ + ">",
                ImmutableList.of(toAddress(user.toUsername(), homeDomain_)),
                null,
                null,
                TEST_SUBJECT,
                text,
                null,
                ImmutableMap.of(AUTO_SUBMITTED, AUTO_GENERATED),
                null,
                null);

        return deliver(message, user.toUsername());
    }

    private DeliveryResult deliver(
            final DeliverMessageRequest message,
            final Username user) throws Exception {
        return mailDelivery_.deliver(DefaultMessageWriter.asBytes(messageComposer_.compose(message)), new Flags(),
                ImmutableList.of(new DeliveryTarget(user.asString(), null))).get(0);
    }

    private DeliverMessageRequest toReply(
            final Message message,
            final Username submitter,
            final MailAddress agentAddress) {
        final String subject = StringUtils.abbreviate(oneLine(message.getSubject()), MAX_SUBJECT_LENGTH);
        final String messageId = oneLine(message.getMessageId());
        final String references = oneLine(fieldBody(message, REFERENCES));

        // Threaded under the original in the sender's mail client.
        final ImmutableMap.Builder<String, String> headers = ImmutableMap.builder();
        headers.put(AUTO_SUBMITTED, AUTO_REPLIED);
        if (messageId != null) {
            headers.put(IN_REPLY_TO, messageId);
            headers.put(REFERENCES, (references == null) ? messageId : references + " " + messageId);
        }

        final String text = "Hello from Jasper!\n\n"
                + "I got your message" + ((subject == null) ? "" : " \"" + subject + "\"")
                + ". For now, saying hello back is all I can do.\n";
        return new DeliverMessageRequest(
                null,
                DISPLAY_NAME + " <" + NAME + "@" + agentAddress.getDomain().asString() + ">",
                ImmutableList.of(toAddress(submitter, agentAddress.getDomain().asString())),
                null,
                null,
                toReplySubject(subject),
                text,
                null,
                headers.build(),
                null,
                null);
    }

    private static String toReplySubject(
            @Nullable final String subject) {
        if (subject == null) {
            return REPLY_PREFIX.trim();
        }

        return subject.toLowerCase(Locale.ROOT).startsWith(REPLY_PREFIX.toLowerCase(Locale.ROOT))
                ? subject
                : REPLY_PREFIX + subject;
    }

    /**
     * The message's header, as a message without a body: reading stops at the blank line.
     */
    private static Message parseHeaders(
            final byte[] rawMessage) throws Exception {
        final DefaultMessageBuilder builder = new DefaultMessageBuilder();
        builder.setMimeEntityConfig(MimeConfig.PERMISSIVE);
        final MessageImpl message = new MessageImpl();
        message.setHeader(builder.parseHeader(new ByteArrayInputStream(rawMessage)));

        return message;
    }

    /**
     * Whether the message says it was sent automatically: {@code Auto-Submitted} present and not
     * {@code no} (RFC 3834).
     */
    private static boolean isAutomatic(
            final Message message) {
        final String autoSubmitted = oneLine(fieldBody(message, AUTO_SUBMITTED));
        return autoSubmitted != null
                && !NOT_AUTO_SUBMITTED.equalsIgnoreCase(StringUtils.substringBefore(autoSubmitted, ";").trim());
    }

    /**
     * A user's address, to write in {@code To}: their username when it is an address itself,
     * otherwise their username at {@code domain} (for a reply, the domain they wrote to Jasper at).
     */
    private static String toAddress(
            final Username user,
            final String domain) {
        return user.hasDomainPart() ? user.asString() : user.asString() + "@" + domain;
    }

    @Nullable
    private static String fieldBody(
            final Message message,
            final String name) {
        final Field field = message.getHeader().getField(name);
        return (field == null) ? null : field.getBody();
    }

    /**
     * A header's text on one line (headers may be folded), or null when there is none.
     */
    @Nullable
    private static String oneLine(
            @Nullable final String value) {
        return StringUtils.trimToNull((value == null) ? null : WHITESPACE.matcher(value).replaceAll(" "));
    }

}
