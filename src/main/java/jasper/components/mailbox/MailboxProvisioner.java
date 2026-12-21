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

package jasper.components.mailbox;

import curacao.annotations.Component;
import curacao.annotations.Injectable;
import curacao.components.ComponentInitializable;
import jasper.components.config.JasperConfig;
import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.MailboxSession;
import org.apache.james.mailbox.SubscriptionManager;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.model.MailboxPath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * At startup, makes sure every configured user has the default set of folders (INBOX, Sent,
 * Drafts, ...) and is subscribed to them. Most clients only show subscribed folders, and
 * creating these up front stops clients from each inventing their own "Sent Messages" vs
 * "Sent Items" variants.
 */
@Component
public final class MailboxProvisioner implements ComponentInitializable {

    private static final Logger LOG = LoggerFactory.getLogger(MailboxProvisioner.class);

    private static final String DEFAULT_MAILBOXES_PROP = "mailboxes.defaults";

    private final UserRepository userRepository_;

    private final MailboxManager mailboxManager_;
    private final SubscriptionManager subscriptionManager_;

    private final List<String> defaultMailboxes_;

    @Injectable
    public MailboxProvisioner(
            final JasperConfig jasperConfig,
            final UserRepository userRepository,
            final MailboxBackend mailboxBackend) {
        userRepository_ = userRepository;
        mailboxManager_ = mailboxBackend.getMailboxManager();
        subscriptionManager_ = mailboxBackend.getSubscriptionManager();
        defaultMailboxes_ = jasperConfig.getJasperConfig().getStringList(DEFAULT_MAILBOXES_PROP);
    }

    @Override
    public void initialize() throws Exception {
        for (final User user : userRepository_.getUsers()) {
            provision(user);
        }
    }

    /**
     * Creates any missing default folders for the user, and subscribes them all.
     */
    public void provision(
            final User user) throws Exception {
        final MailboxSession session = mailboxManager_.createSystemSession(user.toUsername());
        try {
            for (final String mailboxName : defaultMailboxes_) {
                provision(session, mailboxName);
            }
        } finally {
            mailboxManager_.endProcessingRequest(session);
        }
    }

    private void provision(
            final MailboxSession session,
            final String mailboxName) throws Exception {
        final MailboxPath path = MailboxConstants.INBOX.equalsIgnoreCase(mailboxName)
                ? MailboxPath.inbox(session)
                : MailboxPath.forUser(session.getUser(), mailboxName);

        final boolean exists = Boolean.TRUE.equals(Mono.from(mailboxManager_.mailboxExists(path, session)).block());
        if (!exists) {
            mailboxManager_.createMailbox(path, session);
            LOG.info("Created mailbox: {}", path.asString());
        }

        subscriptionManager_.subscribe(session, path);
    }

}
