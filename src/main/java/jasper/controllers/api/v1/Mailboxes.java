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

package jasper.controllers.api.v1;

import com.google.common.collect.ImmutableList;
import com.google.common.io.ByteStreams;
import com.google.common.net.MediaType;
import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.Path;
import curacao.annotations.parameters.convenience.ContentType;
import jakarta.mail.Flags;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.delivery.MailDelivery;
import jasper.components.imap.SpecialUseMailboxTyper;
import jasper.components.mailbox.MailboxBackend;
import jasper.components.users.UserRepository;
import jasper.controllers.api.AbstractApiController;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.entities.api.response.v1.AppendMessageResponse;
import jasper.entities.api.response.v1.MailboxesResponse;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.delivery.DeliveryTarget;
import jasper.exceptions.api.ApiBadRequestException;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.api.ApiNotFoundException;
import jasper.filters.AllowedHostFilter;
import jasper.util.Usernames;
import org.apache.james.core.Username;
import org.apache.james.mailbox.MailboxManager;
import org.apache.james.mailbox.MailboxSession;
import org.apache.james.mailbox.model.MailboxConstants;
import org.apache.james.mailbox.model.MailboxCounters;
import org.apache.james.mailbox.model.MailboxMetaData;
import org.apache.james.mailbox.model.search.MailboxQuery;

import java.io.InputStream;
import java.util.Comparator;
import java.util.List;

import static curacao.annotations.Route.Method.GET;
import static curacao.annotations.Route.Method.POST;
import static curacao.core.servlet.HttpStatus.SC_CREATED;
import static curacao.core.servlet.HttpStatus.SC_REQUEST_ENTITY_TOO_LARGE;

/**
 * Inspect a user's mailboxes, and deliver messages into them without going through IMAP.
 *
 * <pre>
 * curl http://localhost:8080/jasper/api/v1/users/mark/mailboxes
 * curl -H 'Content-Type: message/rfc822' --data-binary @message.eml \
 *     http://localhost:8080/jasper/api/v1/users/mark/mailboxes/INBOX/messages
 * </pre>
 *
 * <p>To compose a message from JSON, or deliver to several mailboxes at once, see {@link Messages}.
 *
 * <p>Note: unauthenticated, so the HTTP listener must stay bound to localhost.
 */
@Controller
public final class Mailboxes extends AbstractApiController {

    /**
     * HTTP 507 Insufficient Storage (RFC 4918): the user's quota is full.
     */
    private static final int SC_INSUFFICIENT_STORAGE = 507;

    /**
     * What a raw message must be posted as.
     */
    private static final MediaType RFC822 = MediaType.create("message", "rfc822");

    private static final Comparator<MailboxesResponse.Mailbox> INBOX_FIRST =
            Comparator.comparing(m -> !MailboxConstants.INBOX.equalsIgnoreCase(m.name()));
    private static final Comparator<MailboxesResponse.Mailbox> INBOX_FIRST_THEN_BY_NAME =
            INBOX_FIRST.thenComparing(MailboxesResponse.Mailbox::name, String.CASE_INSENSITIVE_ORDER);

    private final UserRepository userRepository_;

    private final MailboxManager mailboxManager_;
    private final SpecialUseMailboxTyper mailboxTyper_;
    private final MailDelivery mailDelivery_;

    @Injectable
    public Mailboxes(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final UserRepository userRepository,
            final MailboxBackend mailboxBackend,
            final SpecialUseMailboxTyper mailboxTyper,
            final MailDelivery mailDelivery) {
        super(jasperJacksonObjectMapper);
        userRepository_ = userRepository;
        mailboxManager_ = mailboxBackend.getMailboxManager();
        mailboxTyper_ = mailboxTyper;
        mailDelivery_ = mailDelivery;
    }

    @Route(value = "^/api/v1/users/(?<username>[\\w.@+\\-]+)/mailboxes$",
            methods = GET,
            filters = AllowedHostFilter.class)
    public ApiResponseEntity<MailboxesResponse> listMailboxes(
            @Path("username") final String username) throws Exception {
        final MailboxSession session = openSession(username);
        try {
            // Note: MailboxManager.list(session) is an admin view that returns *every* mailbox
            // in the store; a private-mailboxes query is scoped to the session's user.
            final MailboxQuery query = MailboxQuery.privateMailboxesBuilder(session)
                    .matchesAllMailboxNames()
                    .build();
            final List<MailboxesResponse.Mailbox> mailboxes = mailboxManager_
                    .search(query, MailboxManager.MailboxSearchFetchType.Counters, session)
                    .map(this::toMailbox)
                    .sort(INBOX_FIRST_THEN_BY_NAME)
                    .collectList()
                    .block();

            final Username user = session.getUser();
            return ok(new MailboxesResponse(user.asString(), mailboxes));
        } finally {
            mailboxManager_.endProcessingRequest(session);
        }
    }

    @Route(value = "^/api/v1/users/(?<username>[\\w.@+\\-]+)/mailboxes/(?<mailbox>[\\w.\\-]+)/messages$",
            methods = POST,
            filters = AllowedHostFilter.class)
    public ApiResponseEntity<AppendMessageResponse> appendMessage(
            @Path("username") final String username,
            @Path("mailbox") final String mailbox,
            @ContentType final String contentType,
            final InputStream body) throws Exception {
        requireContentType(contentType, RFC822);
        // Read one byte past the limit so an oversized message can be detected and rejected.
        final byte[] message =
                ByteStreams.toByteArray(ByteStreams.limit(body, MailDelivery.MAX_MESSAGE_SIZE_BYTES + 1));
        if (message.length == 0) {
            throw new ApiBadRequestException("Request body must be a raw RFC 822 message.");
        } else if (message.length > MailDelivery.MAX_MESSAGE_SIZE_BYTES) {
            throw new ApiException(SC_REQUEST_ENTITY_TOO_LARGE, "Message exceeds maximum size of "
                    + MailDelivery.MAX_MESSAGE_SIZE_BYTES + "-bytes.");
        }

        final DeliveryResult result = mailDelivery_.deliver(message, new Flags(),
                ImmutableList.of(new DeliveryTarget(username, mailbox))).getFirst();
        if (!result.delivered()) {
            throw new ApiException(SC_INSUFFICIENT_STORAGE, result.error());
        }

        return status(SC_CREATED, new AppendMessageResponse(result.user(), result.mailbox(), result.uid(),
                message.length));
    }

    private MailboxesResponse.Mailbox toMailbox(
            final MailboxMetaData metaData) {
        final String name = metaData.getPath().getName();
        final MailboxCounters counters = metaData.getCounters();

        return new MailboxesResponse.Mailbox(name, mailboxTyper_.getSpecialUseAttribute(name).orElse(null),
                counters.getCount(), counters.getUnseen());
    }

    private MailboxSession openSession(
            final String username) {
        final Username user = Usernames.parse(username)
                .filter(name -> userRepository_.getUser(name).isPresent())
                .orElseThrow(() -> new ApiNotFoundException("Found no user: " + username));

        return mailboxManager_.createSystemSession(user);
    }

}
