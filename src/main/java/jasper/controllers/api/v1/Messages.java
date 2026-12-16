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

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.RequestBody;
import curacao.annotations.parameters.convenience.ContentType;
import jakarta.mail.Flags;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.controllers.api.AbstractApiController;
import jasper.entities.api.request.v1.DeliverMessageRequest;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.entities.api.response.v1.DeliverMessageResponse;
import jasper.entities.delivery.DeliveryResult;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.filters.AllowedHostFilter;
import org.apache.james.mime4j.dom.Message;
import org.apache.james.mime4j.message.DefaultMessageWriter;

import java.util.List;

import static curacao.annotations.Route.Method.POST;
import static curacao.core.servlet.HttpStatus.SC_CREATED;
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
public final class Messages extends AbstractApiController {

    /**
     * Largest JSON request body: room for a maximum size message once base64 inflates
     * attachments by a third.
     */
    private static final long MAX_REQUEST_BYTES = MailDelivery.MAX_MESSAGE_SIZE_BYTES * 3L / 2L;

    /**
     * HTTP 207 Multi-Status (RFC 4918): some deliveries succeeded, some didn't.
     */
    private static final int SC_MULTI_STATUS = 207;

    /**
     * HTTP 507 Insufficient Storage (RFC 4918): every recipient is over quota.
     */
    private static final int SC_INSUFFICIENT_STORAGE = 507;

    private final MessageComposer messageComposer_;
    private final MailDelivery mailDelivery_;

    @Injectable
    public Messages(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final MessageComposer messageComposer,
            final MailDelivery mailDelivery) {
        super(jasperJacksonObjectMapper);
        messageComposer_ = messageComposer;
        mailDelivery_ = mailDelivery;
    }

    @Route(value = "^/api/v1/messages$",
            methods = POST,
            filters = AllowedHostFilter.class)
    public ApiResponseEntity<DeliverMessageResponse> deliverMessage(
            @ContentType final String contentType,
            @RequestBody(maxSizeInBytes = MAX_REQUEST_BYTES) final DeliverMessageRequest request) throws Exception {
        requireJson(contentType);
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

        final long delivered = deliveries.stream().filter(DeliveryResult::delivered).count();
        final int status;
        if (delivered == deliveries.size()) {
            status = SC_CREATED;
        } else if (delivered == 0L) {
            status = SC_INSUFFICIENT_STORAGE;
        } else {
            status = SC_MULTI_STATUS;
        }

        return status(status, new DeliverMessageResponse(message.getMessageId(), bytes.length, deliveries));
    }

}
