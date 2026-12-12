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

package jasper.entities.api.request.v1;

import jasper.entities.delivery.DeliveryTarget;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Body of {@code POST /api/v1/messages}: a message described as JSON, which the server
 * composes into MIME and delivers.
 *
 * <p>{@code deliverTo} is the envelope: the users and mailboxes the message is put in.
 * {@code to} and {@code cc} are only the headers recipients see, like SMTP's envelope vs.
 * headers, so a message can be delivered to {@code mark}'s INBOX while addressed to anyone.
 */
public record DeliverMessageRequest(
        List<DeliveryTarget> deliverTo,
        String from,
        @Nullable List<String> to,
        @Nullable List<String> cc,
        @Nullable String replyTo,
        @Nullable String subject,
        @Nullable String text,
        @Nullable String html,
        @Nullable Map<String, String> headers,
        @Nullable List<Attachment> attachments,
        @Nullable List<String> flags) {

    /**
     * A file attached to the message; {@code content} is base64, and {@code contentType} is
     * guessed from the filename when omitted.
     */
    public record Attachment(
            String filename,
            @Nullable String contentType,
            String content) {

    }

}
