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

package jasper.components.users;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Iterators;
import com.google.common.collect.Lists;
import com.kolich.security.hash.PasswordHasher;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import curacao.components.ComponentInitializable;
import jakarta.mail.Flags;
import jasper.components.agent.AgentRegistry;
import jasper.components.imap.JamesImapServer;
import jasper.components.imap.SpecialUseMailboxTyper;
import jasper.components.mailbox.MailboxBackend;
import jasper.components.mailbox.MailboxProvisioner;
import jasper.entities.users.ClearedMail;
import jasper.entities.users.MailboxSummary;
import jasper.entities.users.QuotaUsage;
import jasper.entities.users.User;
import jasper.exceptions.users.AccountValidationException;
import jasper.exceptions.users.UserNotFoundException;
import jasper.util.Usernames;
import org.apache.commons.lang3.StringUtils;
import org.apache.james.core.ConnectionDescription;
import org.apache.james.core.Username;
import org.apache.james.core.quota.QuotaCountLimit;
import org.apache.james.core.quota.QuotaCountUsage;
import org.apache.james.core.quota.QuotaSizeLimit;
import org.apache.james.core.quota.QuotaSizeUsage;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.MailboxSession;
import org.apache.james.mailbox.MessageManager;
import org.apache.james.mailbox.exception.MailboxNotFoundException;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.model.MailboxCounters;
import org.apache.james.mailbox.model.MailboxMetaData;
import org.apache.james.mailbox.model.MessageRange;
import org.apache.james.mailbox.model.QuotaRoot;
import org.apache.james.mailbox.model.search.MailboxQuery;
import org.apache.james.mailbox.quota.MaxQuotaManager;
import org.apache.james.mailbox.quota.QuotaManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Everything Remote Manager can do to a user account, with the side effects each change needs
 * beyond {@link UserRepository} storage: creating folders for new users, pushing quota limits
 * into JAMES, kicking open IMAP sessions when access changes, and deleting a user's mail.
 */
@Component
public final class UserAccountManager implements ComponentInitializable {

    private static final Logger LOG = LoggerFactory.getLogger(UserAccountManager.class);

    /**
     * Same character set the HTTP API accepts in a username path segment; at most one "@".
     */
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9._+\\-]+(@[A-Za-z0-9.\\-]+)?$");
    private static final int MAX_USERNAME_LENGTH = 64;

    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserRepository userRepository_;
    private final MailboxProvisioner mailboxProvisioner_;
    private final SpecialUseMailboxTyper mailboxTyper_;
    private final JamesImapServer imapServer_;
    private final AgentRegistry agentRegistry_;

    private final MailboxManager mailboxManager_;
    private final QuotaManager quotaManager_;
    private final MaxQuotaManager maxQuotaManager_;
    private final MailboxBackend mailboxBackend_;

    private final PasswordHasher pwHasher_;

    @Injectable
    public UserAccountManager(
            final UserRepository userRepository,
            final MailboxBackend mailboxBackend,
            final MailboxProvisioner mailboxProvisioner,
            final SpecialUseMailboxTyper mailboxTyper,
            final JamesImapServer imapServer,
            final AgentRegistry agentRegistry) {
        userRepository_ = userRepository;
        agentRegistry_ = agentRegistry;
        mailboxProvisioner_ = mailboxProvisioner;
        mailboxTyper_ = mailboxTyper;
        imapServer_ = imapServer;
        mailboxBackend_ = mailboxBackend;
        mailboxManager_ = mailboxBackend.getMailboxManager();
        quotaManager_ = mailboxBackend.getQuotaManager();
        maxQuotaManager_ = mailboxBackend.getMaxQuotaManager();
        pwHasher_ = new PasswordHasher.Builder()
                .build();
    }

    /**
     * Quota limits live in JAMES's in-memory quota store; push every user's limits into it at startup.
     */
    @Override
    public void initialize() throws Exception {
        for (final User user : userRepository_.getUsers()) {
            applyQuota(user);
        }
    }

    // Reads

    public List<User> getUsers() {
        return userRepository_.getUsers();
    }

    public User getUser(
            final String username) {
        return Usernames.parse(username)
                .flatMap(userRepository_::getUser)
                .orElseThrow(() -> new UserNotFoundException("No such user: " + username));
    }

    @Nullable
    public Instant getLastLogin(
            final User user) {
        return userRepository_.getLastLogin(user.toUsername()).orElse(null);
    }

    public List<MailboxSummary> getMailboxes(
            final User user) throws Exception {
        final MailboxSession session = mailboxManager_.createSystemSession(user.toUsername());
        try {
            return listMailboxes(session).stream()
                    .map(this::toSummary)
                    .sorted(Comparator.comparing((MailboxSummary m) -> !MailboxConstants.INBOX.equals(m.name()))
                            .thenComparing(MailboxSummary::name, String.CASE_INSENSITIVE_ORDER))
                    .collect(ImmutableList.toImmutableList());
        } finally {
            mailboxManager_.endProcessingRequest(session);
        }
    }

    public QuotaUsage getQuotaUsage(
            final User user) throws Exception {
        final QuotaManager.Quotas quotas = quotaManager_.getQuotas(quotaRoot(user));
        final QuotaSizeUsage storageUsed = quotas.getStorageQuota().getUsed();
        final QuotaSizeLimit storageLimit = quotas.getStorageQuota().getLimit();
        final QuotaCountUsage messagesUsed = quotas.getMessageQuota().getUsed();
        final QuotaCountLimit messageLimit = quotas.getMessageQuota().getLimit();

        return new QuotaUsage(
                storageUsed.asLong(),
                storageLimit.isUnlimited() ? null : storageLimit.asLong(),
                messagesUsed.asLong(),
                messageLimit.isUnlimited() ? null : messageLimit.asLong());
    }

    public List<ConnectionDescription> getConnections(
            final User user) {
        return imapServer_.getConnections(user.toUsername());
    }

    // Writes

    public User createUser(
            final String username,
            final String password,
            @Nullable final String fullName,
            final boolean admin) throws Exception {
        final String trimmed = StringUtils.trimToEmpty(username);
        if (!USERNAME_PATTERN.matcher(trimmed).matches() || trimmed.length() > MAX_USERNAME_LENGTH) {
            throw new AccountValidationException("Usernames may contain letters, digits, and . _ + - "
                    + "with an optional @domain, up to " + MAX_USERNAME_LENGTH + " characters.");
        } else if (agentRegistry_.isReserved(Username.of(trimmed))) {
            throw new AccountValidationException("'" + trimmed + "' is reserved for one of Jasper's own mail "
                    + "agents.");
        } else if (userRepository_.getUser(Username.of(trimmed)).isPresent()) {
            throw new AccountValidationException("A user named '" + trimmed + "' already exists.");
        }

        validatePassword(password);

        final User user = new User(trimmed, pwHasher_.hash(password), StringUtils.trimToNull(fullName),
                true, admin, null, null, Instant.now());
        userRepository_.create(user);
        mailboxProvisioner_.provision(user);
        LOG.info("Created user: {}", trimmed);

        return user;
    }

    public void updateGeneral(
            final String actingAdmin,
            final String username,
            @Nullable final String fullName,
            final boolean enabled,
            final boolean admin) {
        final User user = getUser(username);
        if (user.username().equals(actingAdmin) && (!enabled || !admin)) {
            throw new AccountValidationException("You can't disable your own account or remove your own "
                    + "admin rights; ask another administrator.");
        }

        userRepository_.update(user.withGeneral(StringUtils.trimToNull(fullName), enabled, admin));
        if (user.enabled() && !enabled) {
            imapServer_.disconnect(user.toUsername());
        }

        LOG.info("Updated user: {} (enabled: {}, admin: {})", username, enabled, admin);
    }

    /**
     * Sets the user's quota limits and applies them immediately.
     *
     * <p>{@code storageMegabytes}: the storage limit in MB, or null for unlimited.
     * {@code messages}: the message count limit, or null for unlimited.
     */
    public void setQuota(
            final String username,
            @Nullable final Long storageMegabytes,
            @Nullable final Long messages) throws Exception {
        if ((storageMegabytes != null && storageMegabytes < 0) || (messages != null && messages < 0)) {
            throw new AccountValidationException("Quota limits can't be negative; leave a field empty for unlimited.");
        }

        final User updated = getUser(username).withQuota(
                (storageMegabytes == null) ? null : storageMegabytes * 1024L * 1024L, messages);
        userRepository_.update(updated);
        applyQuota(updated);
        LOG.info("Set quota for user: {} (storage: {} MB, messages: {})", username, storageMegabytes, messages);
    }

    public void disconnect(
            final String username) {
        final User user = getUser(username);
        imapServer_.disconnect(user.toUsername());
    }

    /**
     * Deletes every message in every mailbox of every user, as {@code actingAdmin} asked. The
     * mailboxes themselves stay. Through JAMES, as a mail client's EXPUNGE would: quotas follow,
     * and connected clients are told the messages are gone.
     */
    public ClearedMail clearAllMail(
            final String actingAdmin) throws Exception {
        final List<User> users = getUsers();
        int mailboxes = 0;
        long messages = 0L;
        for (final User user : users) {
            final MailboxSession session = mailboxManager_.createSystemSession(user.toUsername());
            try {
                for (final MailboxMetaData metaData : listMailboxes(session)) {
                    final MessageManager mailbox;
                    try {
                        mailbox = mailboxManager_.getMailbox(metaData.getPath(), session);
                    } catch (final MailboxNotFoundException e) {
                        // Deleted or renamed by a mail client since it was listed: nothing to clear.
                        continue;
                    }

                    mailbox.setFlags(new Flags(Flags.Flag.DELETED), MessageManager.FlagsUpdateMode.ADD,
                            MessageRange.all(), session);
                    final int expunged = Iterators.size(mailbox.expunge(MessageRange.all(), session));
                    if (expunged > 0) {
                        messages += expunged;
                        mailboxes++;
                    }
                }
            } finally {
                mailboxManager_.endProcessingRequest(session);
            }
        }

        LOG.info("Deleted all mail, as {} asked: {} messages in {} mailboxes of {} users.", actingAdmin, messages,
                mailboxes, users.size());
        return new ClearedMail(users.size(), mailboxes, messages);
    }

    public void deleteUser(
            final String actingAdmin,
            final String username) throws Exception {
        final User user = getUser(username);
        if (user.username().equals(actingAdmin)) {
            throw new AccountValidationException("You can't delete your own account.");
        }

        imapServer_.disconnect(user.toUsername());
        final MailboxSession session = mailboxManager_.createSystemSession(user.toUsername());
        try {
            // Deepest first, so children are gone before their parents.
            for (final MailboxMetaData metaData : Lists.reverse(listMailboxes(session))) {
                mailboxManager_.deleteMailbox(metaData.getPath(), session);
            }
        } finally {
            mailboxManager_.endProcessingRequest(session);
        }

        maxQuotaManager_.removeMaxStorage(quotaRoot(user));
        maxQuotaManager_.removeMaxMessage(quotaRoot(user));
        userRepository_.delete(user.toUsername());
        LOG.info("Deleted user and all of their mail: {}", username);
    }

    // Helpers

    private static void validatePassword(
            final String password) {
        if (StringUtils.length(password) < MIN_PASSWORD_LENGTH) {
            throw new AccountValidationException("Passwords must be at least " + MIN_PASSWORD_LENGTH
                    + " characters.");
        }
    }

    /**
     * The user's own mailboxes, sorted by full name (so a parent sorts before its children).
     */
    private List<MailboxMetaData> listMailboxes(
            final MailboxSession session) {
        final MailboxQuery query = MailboxQuery.privateMailboxesBuilder(session)
                .matchesAllMailboxNames()
                .build();
        return mailboxManager_.search(query, MailboxManager.MailboxSearchFetchType.Counters, session)
                .sort(Comparator.comparing((MailboxMetaData m) -> m.getPath().getName()))
                .collectList()
                .block();
    }

    private MailboxSummary toSummary(
            final MailboxMetaData metaData) {
        final String name = metaData.getPath().getName();
        final MailboxCounters counters = metaData.getCounters();

        return new MailboxSummary(name, mailboxTyper_.getSpecialUseAttribute(name).orElse(null), counters.getCount(),
                counters.getUnseen());
    }

    private QuotaRoot quotaRoot(
            final User user) {
        return mailboxBackend_.getQuotaRootResolver().forUser(user.toUsername());
    }

    private void applyQuota(
            final User user) throws Exception {
        final QuotaRoot root = quotaRoot(user);
        if (user.quotaStorageBytes() == null) {
            maxQuotaManager_.removeMaxStorage(root);
        } else {
            maxQuotaManager_.setMaxStorage(root, QuotaSizeLimit.size(user.quotaStorageBytes()));
        }

        if (user.quotaMessages() == null) {
            maxQuotaManager_.removeMaxMessage(root);
        } else {
            maxQuotaManager_.setMaxMessage(root, QuotaCountLimit.count(user.quotaMessages()));
        }
    }

}
