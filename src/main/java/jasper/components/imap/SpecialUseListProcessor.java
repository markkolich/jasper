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

import org.apache.james.imap.api.message.response.StatusResponseFactory;
import org.apache.james.imap.api.process.ImapSession;
import org.apache.james.imap.api.process.MailboxType;
import org.apache.james.imap.api.process.MailboxTyper;
import org.apache.james.imap.main.PathConverter;
import org.apache.james.imap.message.request.ListRequest;
import org.apache.james.imap.processor.ListProcessor;
import org.apache.james.imap.processor.StatusProcessor;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.SubscriptionManager;
import org.apache.james.mailbox.model.MailboxPath;
import org.apache.james.metrics.api.MetricFactory;

/**
 * JAMES's LIST processor, except special-use attributes are always included.
 *
 * <p>Stock JAMES only includes them when the client explicitly asks with
 * {@code LIST "" "*" RETURN (SPECIAL-USE)}. RFC 6154 lets a server include them in a plain
 * {@code LIST} too, and many clients (including Apple Mail) only ever send a plain LIST,
 * as Dovecot has always returned the attributes there.
 */
public final class SpecialUseListProcessor extends ListProcessor<ListRequest> {

    public SpecialUseListProcessor(
            final MailboxManager mailboxManager,
            final StatusResponseFactory statusResponseFactory,
            final MetricFactory metricFactory,
            final SubscriptionManager subscriptionManager,
            final MailboxTyper mailboxTyper) {
        super(mailboxManager, statusResponseFactory, metricFactory, subscriptionManager,
                statusProcessor(mailboxManager, statusResponseFactory, metricFactory),
                mailboxTyper, PathConverter.Factory.DEFAULT);
    }

    @Override
    protected MailboxType getMailboxType(
            final ListRequest listRequest,
            final ImapSession session,
            final MailboxPath path) {
        return mailboxTyper.getMailboxType(session, path);
    }

    private static StatusProcessor statusProcessor(
            final MailboxManager mailboxManager,
            final StatusResponseFactory statusResponseFactory,
            final MetricFactory metricFactory) {
        return new StatusProcessor(mailboxManager, statusResponseFactory, metricFactory, PathConverter.Factory.DEFAULT);
    }

}
