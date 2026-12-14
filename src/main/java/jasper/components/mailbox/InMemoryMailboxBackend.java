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

package jasper.components.mailbox;

import com.google.common.collect.ImmutableSet;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.metrics.JasperMetrics;
import jasper.components.users.UserRepository;
import org.apache.james.events.EventBus;
import org.apache.james.events.InVMEventBus;
import org.apache.james.events.MemoryEventDeadLetters;
import org.apache.james.events.RetryBackoffConfiguration;
import org.apache.james.events.delivery.InVmEventDelivery;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.SubscriptionManager;
import org.apache.james.mailbox.acl.UnionMailboxACLResolver;
import org.apache.james.mailbox.inmemory.InMemoryMailboxManager;
import org.apache.james.mailbox.inmemory.InMemoryMailboxSessionMapperFactory;
import org.apache.james.mailbox.inmemory.InMemoryMessageId;
import org.apache.james.mailbox.inmemory.quota.InMemoryCurrentQuotaManager;
import org.apache.james.mailbox.inmemory.quota.InMemoryPerUserMaxQuotaManager;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.quota.MaxQuotaManager;
import org.apache.james.mailbox.quota.QuotaManager;
import org.apache.james.mailbox.quota.UserQuotaRootResolver;
import org.apache.james.mailbox.store.JVMMailboxPathLocker;
import org.apache.james.mailbox.store.PreDeletionHooks;
import org.apache.james.mailbox.store.SessionProviderImpl;
import org.apache.james.mailbox.store.StoreAttachmentManager;
import org.apache.james.mailbox.store.StoreMailboxAnnotationManager;
import org.apache.james.mailbox.store.StoreMessageIdManager;
import org.apache.james.mailbox.store.StoreRightManager;
import org.apache.james.mailbox.store.StoreSubscriptionManager;
import org.apache.james.mailbox.store.event.MailboxAnnotationListener;
import org.apache.james.mailbox.store.extractor.DefaultTextExtractor;
import org.apache.james.mailbox.store.mail.NaiveThreadIdGuessingAlgorithm;
import org.apache.james.mailbox.store.mail.model.impl.MessageParserImpl;
import org.apache.james.mailbox.store.quota.CurrentQuotaCalculator;
import org.apache.james.mailbox.store.quota.DefaultUserQuotaRootResolver;
import org.apache.james.mailbox.store.quota.ListeningCurrentQuotaUpdater;
import org.apache.james.mailbox.store.quota.QuotaComponents;
import org.apache.james.mailbox.store.quota.StoreQuotaManager;
import org.apache.james.mailbox.store.search.SimpleMessageSearchIndex;
import org.apache.james.metrics.api.MetricFactory;

import java.time.Clock;

/**
 * Hand-wires the JAMES mailbox "store" on top of in-memory mappers. Everything is lost on
 * restart. This mirrors what JAMES's Guice {@code MemoryMailboxModule} (and the test-only
 * {@code InMemoryIntegrationResources}) assemble, minus Guice.
 *
 * <p>Reading top to bottom shows how the pieces of a JAMES mailbox server fit together:
 * mappers persist mailboxes and messages; the event bus fans out "message added",
 * "flags changed", etc. so that IDLE-ing IMAP sessions see new mail; rights, quotas,
 * annotations and search are all layered on top of the same mappers.
 */
@Component
public final class InMemoryMailboxBackend implements MailboxBackend {

    private final InMemoryMailboxManager mailboxManager_;
    private final SubscriptionManager subscriptionManager_;
    private final EventBus eventBus_;
    private final QuotaManager quotaManager_;
    private final MaxQuotaManager maxQuotaManager_;
    private final UserQuotaRootResolver quotaRootResolver_;

    @Injectable
    public InMemoryMailboxBackend(
            final UserRepository userRepository,
            final JasperMetrics jasperMetrics) {
        final MetricFactory metricFactory = jasperMetrics.getMetricFactory();
        final Clock clock = Clock.systemUTC();

        // Storage: in-memory mappers for mailboxes, messages, subscriptions, ACLs, annotations.
        final InMemoryMailboxSessionMapperFactory mapperFactory = new InMemoryMailboxSessionMapperFactory(clock);

        // Events: synchronous, in-process delivery with retries + a dead-letter store.
        eventBus_ = new InVMEventBus(new InVmEventDelivery(metricFactory),
                RetryBackoffConfiguration.DEFAULT, new MemoryEventDeadLetters());

        // Who can see what (shared mailboxes are an IMAP ACL extension, RFC 4314).
        final StoreRightManager rightManager = new StoreRightManager(mapperFactory,
                new UnionMailboxACLResolver(), eventBus_);
        final StoreMailboxAnnotationManager annotationManager = new StoreMailboxAnnotationManager(mapperFactory,
                rightManager, MailboxConstants.DEFAULT_LIMIT_ANNOTATIONS_ON_MAILBOX,
                MailboxConstants.DEFAULT_LIMIT_ANNOTATION_SIZE);

        // Authentication is delegated to our own user repository.
        final SessionProviderImpl sessionProvider = new SessionProviderImpl(userRepository, userRepository);

        // Quotas: per-user limits (none set by default) and current usage tracking.
        final InMemoryPerUserMaxQuotaManager maxQuotaManager = new InMemoryPerUserMaxQuotaManager();
        maxQuotaManager_ = maxQuotaManager;
        final DefaultUserQuotaRootResolver quotaRootResolver =
                new DefaultUserQuotaRootResolver(sessionProvider, mapperFactory);
        final InMemoryCurrentQuotaManager currentQuotaManager = new InMemoryCurrentQuotaManager(
                new CurrentQuotaCalculator(mapperFactory, quotaRootResolver), sessionProvider);
        quotaManager_ = new StoreQuotaManager(currentQuotaManager, maxQuotaManager);
        quotaRootResolver_ = quotaRootResolver;
        final QuotaComponents quotaComponents = new QuotaComponents(maxQuotaManager, quotaManager_,
                quotaRootResolver_);

        final InMemoryMessageId.Factory messageIdFactory = new InMemoryMessageId.Factory();
        final PreDeletionHooks preDeletionHooks = new PreDeletionHooks(ImmutableSet.of(), metricFactory);
        final StoreMessageIdManager messageIdManager = new StoreMessageIdManager(rightManager, mapperFactory,
                eventBus_, quotaManager_, quotaRootResolver_, preDeletionHooks);
        final StoreAttachmentManager attachmentManager = new StoreAttachmentManager(mapperFactory, messageIdManager);

        // Search: a brute force index that scans every message on each IMAP SEARCH. Fine for a
        // handful of mailboxes; JAMES's Lucene index is the upgrade path.
        final SimpleMessageSearchIndex searchIndex = new SimpleMessageSearchIndex(mapperFactory, mapperFactory,
                new DefaultTextExtractor(), attachmentManager);

        mailboxManager_ = new InMemoryMailboxManager(
                mapperFactory,
                sessionProvider,
                new JVMMailboxPathLocker(),
                new MessageParserImpl(),
                messageIdFactory,
                eventBus_,
                annotationManager,
                rightManager,
                quotaComponents,
                searchIndex,
                preDeletionHooks,
                new NaiveThreadIdGuessingAlgorithm(),
                clock);

        // Keep quota usage and annotations in sync as messages/mailboxes come and go.
        eventBus_.register(new ListeningCurrentQuotaUpdater(currentQuotaManager, quotaRootResolver_,
                eventBus_, quotaManager_));
        eventBus_.register(new MailboxAnnotationListener(mapperFactory, sessionProvider));

        subscriptionManager_ = new StoreSubscriptionManager(mapperFactory, mapperFactory, eventBus_);
    }

    @Override
    public MailboxManager getMailboxManager() {
        return mailboxManager_;
    }

    @Override
    public SubscriptionManager getSubscriptionManager() {
        return subscriptionManager_;
    }

    @Override
    public EventBus getEventBus() {
        return eventBus_;
    }

    @Override
    public QuotaManager getQuotaManager() {
        return quotaManager_;
    }

    @Override
    public MaxQuotaManager getMaxQuotaManager() {
        return maxQuotaManager_;
    }

    @Override
    public UserQuotaRootResolver getQuotaRootResolver() {
        return quotaRootResolver_;
    }

}
