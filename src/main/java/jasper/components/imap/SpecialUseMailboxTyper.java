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

import com.google.common.collect.ImmutableMap;
import com.typesafe.config.ConfigObject;
import com.typesafe.config.ConfigValue;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.config.JasperConfig;
import jasper.exceptions.JasperException;
import org.apache.james.imap.api.process.ImapSession;
import org.apache.james.imap.api.process.MailboxType;
import org.apache.james.imap.api.process.MailboxTyper;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.model.MailboxPath;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Decides which mailboxes carry an RFC 6154 special-use attribute ({@code \Sent},
 * {@code \Drafts}, {@code \Trash}, ...) in LIST responses, so that clients use the server's
 * folders instead of creating their own "Sent Messages" / "Deleted Items" variants.
 *
 * <p>Configured by mailbox name under {@code jasper.mailboxes.special-use}:
 *
 * <pre>
 * special-use {
 *   Sent = sent
 *   Junk = junk
 * }
 * </pre>
 *
 * JAMES's own {@code DefaultMailboxTyper} hard-codes the names it recognizes (and expects
 * "Spam", not "Junk"); this one is driven entirely by config.
 */
@Component
public final class SpecialUseMailboxTyper implements MailboxTyper {

    private static final String SPECIAL_USE_PROP = "mailboxes.special-use";

    /**
     * RFC 6154 role names, as written in config, to JAMES's mailbox types.
     */
    private static final Map<String, MailboxType> ROLES = ImmutableMap.<String, MailboxType>builder()
            .put("all", MailboxType.ALLMAIL)
            .put("archive", MailboxType.ARCHIVE)
            .put("drafts", MailboxType.DRAFTS)
            .put("flagged", MailboxType.STARRED)
            .put("junk", MailboxType.SPAM)
            .put("sent", MailboxType.SENT)
            .put("trash", MailboxType.TRASH)
            .build();

    private final Map<String, MailboxType> mailboxTypes_;

    @Injectable
    public SpecialUseMailboxTyper(
            final JasperConfig jasperConfig) {
        final ConfigObject specialUse = jasperConfig.getJasperConfig().getObject(SPECIAL_USE_PROP);

        final ImmutableMap.Builder<String, MailboxType> builder = ImmutableMap.builder();
        for (final Map.Entry<String, ConfigValue> entry : specialUse.entrySet()) {
            final String mailboxName = entry.getKey();
            final ConfigValue value = entry.getValue();
            final String role = String.valueOf(value.unwrapped()).toLowerCase(Locale.ROOT);
            final MailboxType type = ROLES.get(role);
            if (type == null) {
                throw new JasperException("Unknown special-use role '" + role + "' for mailbox '"
                        + mailboxName + "' in '" + SPECIAL_USE_PROP + "'; expected one of: " + ROLES.keySet());
            } else if (MailboxConstants.INBOX.equalsIgnoreCase(mailboxName)) {
                throw new JasperException("INBOX cannot have a special-use role in '" + SPECIAL_USE_PROP + "'.");
            }

            builder.put(mailboxName, type);
        }

        mailboxTypes_ = builder.buildOrThrow();
    }

    @Override
    public MailboxType getMailboxType(
            final ImapSession session,
            final MailboxPath path) {
        // Only label the user's own mailboxes, never ones shared with them by someone else.
        if (!path.belongsTo(session.getMailboxSession())) {
            return MailboxType.OTHER;
        }

        return getMailboxType(path.getName());
    }

    /**
     * The type of one of a user's own mailboxes, by name. INBOX is typed too, which only
     * matters for the legacy XLIST command ({@code \Inbox}); RFC 6154 has no INBOX attribute.
     */
    public MailboxType getMailboxType(
            final String mailboxName) {
        if (MailboxConstants.INBOX.equalsIgnoreCase(mailboxName)) {
            return MailboxType.INBOX;
        }

        return mailboxTypes_.getOrDefault(mailboxName, MailboxType.OTHER);
    }

    /**
     * The RFC 6154 attribute (e.g. {@code \Sent}) for one of a user's own mailboxes, if any.
     */
    public Optional<String> getSpecialUseAttribute(
            final String mailboxName) {
        final MailboxType type = getMailboxType(mailboxName);
        return Optional.ofNullable(type.getRfc6154attributeName());
    }

}
