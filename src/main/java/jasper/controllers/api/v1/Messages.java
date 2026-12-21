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

package jasper.controllers.api.v1;

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.RequestBody;
import curacao.entities.ResponseEntity;
import jakarta.mail.Flags;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.controllers.AbstractController;
import jasper.entities.api.request.v1.DeliverMessageRequest;
import jasper.entities.api.response.v1.DeliverMessageResponse;
import jasper.entities.delivery.DeliveryResult;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.filters.JsonContentTypeFilter;
import org.apache.james.mime4j.dom.Message;
import org.apache.james.mime4j.message.DefaultMessageWriter;

import java.util.List;

import static curacao.annotations.Route.Method.POST;
import static curacao.core.servlet.HttpStatus.SC_CREATED;
import static curacao.core.servlet.HttpStatus.SC_INSUFFICIENT_STORAGE;
import static curacao.core.servlet.HttpStatus.SC_MULTI_STATUS;
import static curacao.core.servlet.HttpStatus.SC_REQUEST_ENTITY_TOO_LARGE;

/**
 * Delivers a message described as JSON (sender, recipients, subject, text and/or HTML body,
 * attachments) into one or more users' mailboxes. The server composes the MIME message.
 *
 * <pre>
 * curl -H 'Content-Type: application/json' http://localhost:8080/jasper/api/v1/messages -d '{
 *   "deliverTo": [{"user": "mark"}, {"user": "alice", "mailbox": "Archive"}],
 *   "from": "Home Assistant &lt;ha@home.lan&gt;",
 *   "subject": "Garage door is open",
 *   "text": "The garage door has been open for 10 minutes."
 * }'
 * </pre>
 *
 * <p>Responds 201 when every delivery succeeded, 207 when some did, and 507 when none did
 * (every target over quota); {@code deliveries} has the outcome of each. An unknown user or
 * mailbox fails the whole request with a 404 before anything is delivered.
 *
 * <p>Note: unauthenticated, so the HTTP listener must stay bound to localhost.
 */
@Controller
public final class Messages extends AbstractController {

    /**
     * Largest JSON request body: room for a maximum size message once base64 inflates
     * attachments by a third.
     */
    private static final long MAX_REQUEST_BYTES = MailDelivery.MAX_MESSAGE_SIZE_BYTES * 3L / 2L;

    private final MessageComposer messageComposer_;
    private final MailDelivery mailDelivery_;

    @Injectable
    public Messages(
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery) {
        messageComposer_ = messageComposer;
        mailDelivery_ = mailDelivery;
    }

    @Route(value = "^/api/v1/messages$",
            methods = POST,
            filters = JsonContentTypeFilter.class)
    public ResponseEntity<DeliverMessageResponse> deliverMessage(
            @RequestBody(maxSizeInBytes = MAX_REQUEST_BYTES) final DeliverMessageRequest request) throws Exception {
        if (request.deliverTo() == null || request.deliverTo().isEmpty()) {
            throw new InvalidMessageException("'deliverTo' must list at least one target, e.g. "
                    + "[{\"user\": \"mark\"}] (mailbox defaults to INBOX).");
        }

        final Flags flags = MailDelivery.parseFlags(request.flags());

        final Message message = messageComposer_.compose(request);
        final byte[] bytes = DefaultMessageWriter.asBytes(message);
        if (bytes.length > MailDelivery.MAX_MESSAGE_SIZE_BYTES) {
            throw new ApiException(SC_REQUEST_ENTITY_TOO_LARGE, "Message exceeds maximum size of "
                    + MailDelivery.MAX_MESSAGE_SIZE_BYTES + "-bytes.");
        }

        final List<DeliveryResult> deliveries = mailDelivery_.deliver(bytes, flags, request.deliverTo());

        final DeliverMessageResponse delivered =
                new DeliverMessageResponse(message.getMessageId(), bytes.length, deliveries);

        return ResponseEntity.status(statusOf(deliveries)).body(delivered);
    }

    /**
     * A 201 when every delivery succeeded, a 207 when some did, and a 507 when none did (every
     * target over quota).
     */
    private static int statusOf(
            final List<DeliveryResult> deliveries) {
        final long delivered = deliveries.stream().filter(DeliveryResult::delivered).count();
        if (delivered == deliveries.size()) {
            return SC_CREATED;
        } else if (delivered == 0L) {
            return SC_INSUFFICIENT_STORAGE;
        }

        return SC_MULTI_STATUS;
    }

}
