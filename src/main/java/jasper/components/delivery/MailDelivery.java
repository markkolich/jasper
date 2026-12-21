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

package jasper.components.delivery;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.primitives.Bytes;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jakarta.mail.Flags;
import jasper.components.imap.ImapConfig;
import jasper.components.mailbox.MailboxBackend;
import jasper.components.users.UserRepository;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.delivery.DeliveryTarget;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.exceptions.delivery.UnknownMailboxException;
import jasper.exceptions.users.UserNotFoundException;
import jasper.util.JasperVersion;
import jasper.util.LineEndings;
import org.apache.commons.lang3.StringUtils;
import org.apache.james.core.Username;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.MailboxSession;
import org.apache.james.mailbox.MessageManager;
import org.apache.james.mailbox.MessageUid;
import org.apache.james.mailbox.exception.MailboxException;
import org.apache.james.mailbox.exception.MailboxNotFoundException;
import org.apache.james.mailbox.exception.OverQuotaException;
import org.apache.james.mailbox.model.ComposedMessageId;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.model.MailboxPath;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Delivers a raw RFC 822 message into users' mailboxes, the server side equivalent of an IMAP
 * APPEND into each one (it lands as \Recent, and IDLE-ing clients are notified).
 *
 * <p>Every target is checked (user and mailbox exist) before anything is delivered, so a typo
 * fails the whole request instead of delivering to some mailboxes. A full quota can only be
 * detected while appending, so that is reported per target instead.
 */
@Component
public final class MailDelivery {

    /**
     * Largest message accepted for delivery, before its line endings are made CRLF and the trace
     * header is added.
     */
    public static final long MAX_MESSAGE_SIZE_BYTES = 25L * 1024L * 1024L;

    private static final String DELIVERED_HEADER = "X-Jasper-Delivered";

    private static final Map<String, Flags.Flag> SYSTEM_FLAGS = ImmutableMap.of(
            "\\answered", Flags.Flag.ANSWERED,
            "\\deleted", Flags.Flag.DELETED,
            "\\draft", Flags.Flag.DRAFT,
            "\\flagged", Flags.Flag.FLAGGED,
            "\\seen", Flags.Flag.SEEN);

    /**
     * An IMAP keyword (user flag), e.g. {@code $Important}: an atom (RFC 3501).
     */
    private static final Pattern KEYWORD = Pattern.compile("^[\\x21-\\x7E&&[^(){%*\"\\\\\\]]]+$");

    private final UserRepository userRepository_;

    private final MailboxManager mailboxManager_;

    private final String helloName_;

    @Injectable
    public MailDelivery(
            final UserRepository userRepository,
            final MailboxBackend mailboxBackend,
            final ImapConfig imapConfig) {
        userRepository_ = userRepository;
        mailboxManager_ = mailboxBackend.getMailboxManager();
        helloName_ = imapConfig.getHelloName();
    }

    /**
     * Delivers {@code message} to every target, once per distinct user and mailbox, and
     * returns one result per delivery in the order given. A message saved with Unix line
     * endings is stored with CRLF ones, as IMAP clients expect ({@link LineEndings}).
     *
     * @throws UserNotFoundException if a target names a user that doesn't exist
     * @throws UnknownMailboxException if a target names a mailbox its user doesn't have
     */
    public List<DeliveryResult> deliver(
            final byte[] message,
            final Flags flags,
            final List<DeliveryTarget> targets) throws MailboxException {
        final Map<Username, MailboxSession> sessions = Maps.newLinkedHashMap();
        try {
            // Resolve every target before delivering to any of them.
            final Map<MailboxPath, MessageManager> mailboxes = Maps.newLinkedHashMap();
            for (final DeliveryTarget target : targets) {
                final Username user = toUsername(target.user());
                final MailboxSession session = sessions.computeIfAbsent(user, mailboxManager_::createSystemSession);
                final MailboxPath path = toPath(session, target.mailbox());
                if (!mailboxes.containsKey(path)) {
                    mailboxes.put(path, getMailbox(path, session, target));
                }
            }

            final byte[] traced = withDeliveryHeader(LineEndings.toCrlf(message));
            final List<DeliveryResult> results = Lists.newArrayList();
            for (final Map.Entry<MailboxPath, MessageManager> mailbox : mailboxes.entrySet()) {
                final MailboxPath path = mailbox.getKey();
                final Username user = path.getUser();
                final MailboxSession session = sessions.get(user);
                final MessageManager.AppendCommand appendCommand = MessageManager.AppendCommand.builder()
                        .withFlags(flags)
                        // Marked \Recent so that clients treat it as newly arrived mail.
                        .recent()
                        .build(traced);
                try {
                    final MessageManager.AppendResult result = mailbox.getValue().appendMessage(appendCommand, session);
                    final ComposedMessageId id = result.getId();
                    final MessageUid uid = id.getUid();
                    results.add(DeliveryResult.delivered(user.asString(), path.getName(), uid.asLong()));
                } catch (final OverQuotaException e) {
                    // The one failure reported per target; SMTP's LocalDeliveryHook relies on that
                    // to tell its client the mailbox is full.
                    results.add(DeliveryResult.failed(user.asString(), path.getName(),
                            "The user is over quota: " + e.getMessage()));
                }
            }

            return results;
        } finally {
            sessions.values().forEach(mailboxManager_::endProcessingRequest);
        }
    }

    /**
     * Parses IMAP flags: system flags ({@code \Seen}, {@code \Flagged}, {@code \Answered},
     * {@code \Draft}, {@code \Deleted}, any case) and keywords ({@code $Important}).
     */
    public static Flags parseFlags(
            @Nullable final List<String> names) {
        final Flags flags = new Flags();
        if (names == null) {
            return flags;
        }

        for (final String name : names) {
            final Flags.Flag systemFlag = SYSTEM_FLAGS.get(StringUtils.defaultString(name).toLowerCase(Locale.ROOT));
            if (systemFlag != null) {
                flags.add(systemFlag);
            } else if (name != null && !name.startsWith("\\") && KEYWORD.matcher(name).matches()) {
                flags.add(name);
            } else {
                throw new InvalidMessageException("Invalid flag: " + name + " (expected \\Seen, \\Flagged, "
                        + "\\Answered, \\Draft, \\Deleted, or a keyword like $Important).");
            }
        }

        return flags;
    }

    private Username toUsername(
            @Nullable final String user) {
        if (StringUtils.isBlank(user)) {
            throw new InvalidMessageException("Every delivery target needs a 'user'.");
        }

        final Username username;
        try {
            username = Username.of(user);
        } catch (final IllegalArgumentException e) {
            throw new UserNotFoundException("Found no user: " + user);
        }

        if (userRepository_.getUser(username).isEmpty()) {
            throw new UserNotFoundException("Found no user: " + user);
        }

        return username;
    }

    private static MailboxPath toPath(
            final MailboxSession session,
            @Nullable final String mailbox) {
        if (StringUtils.isBlank(mailbox) || MailboxConstants.INBOX.equalsIgnoreCase(mailbox)) {
            return MailboxPath.inbox(session);
        }

        return MailboxPath.forUser(session.getUser(), mailbox);
    }

    private MessageManager getMailbox(
            final MailboxPath path,
            final MailboxSession session,
            final DeliveryTarget target) throws MailboxException {
        try {
            return mailboxManager_.getMailbox(path, session);
        } catch (final MailboxNotFoundException e) {
            throw new UnknownMailboxException("Found no mailbox '" + path.getName() + "' for user: "
                    + target.user(), e);
        }
    }

    /**
     * The message with a trace header on top, the way a mail server adds {@code Received:}:
     * "X-Jasper-Delivered: by host (Jasper 0.1, build 0bc0a3b); Sat, 12 Dec 2026 15:40:00 -0800".
     * Whatever way it came in, a delivered message says which server and build put it there, and
     * when.
     */
    private byte[] withDeliveryHeader(
            final byte[] message) {
        final String header = DELIVERED_HEADER + ": by " + helloName_ + " (" + JasperVersion.describe() + "); "
                + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now()) + "\r\n";

        return Bytes.concat(header.getBytes(StandardCharsets.US_ASCII), message);
    }

}
