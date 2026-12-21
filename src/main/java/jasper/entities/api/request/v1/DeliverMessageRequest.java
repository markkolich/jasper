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

package jasper.entities.api.request.v1;

import jasper.entities.delivery.DeliveryTarget;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * Body of {@code POST /api/v1/messages}: a message described as JSON, which the server
 * composes into MIME and delivers.
 *
 * <p>{@code deliverTo}: the envelope: the users and mailboxes the message is put in. {@code to} and
 * {@code cc} are only the headers recipients see, like SMTP's envelope vs. headers, so a message
 * can be delivered to {@code mark}'s INBOX while addressed to anyone.
 */
public record DeliverMessageRequest(
        @Nullable List<DeliveryTarget> deliverTo,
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

    /**
     * Builds a {@code DeliverMessageRequest}, each value named. Nothing is checked here:
     * {@code MessageComposer} validates the request, as it does a body Jackson binds.
     */
    public static final class Builder {

        private @Nullable List<DeliveryTarget> deliverTo_;
        private String from_;
        private @Nullable List<String> to_;
        private @Nullable List<String> cc_;
        private @Nullable String replyTo_;
        private @Nullable String subject_;
        private @Nullable String text_;
        private @Nullable String html_;
        private @Nullable Map<String, String> headers_;
        private @Nullable List<Attachment> attachments_;
        private @Nullable List<String> flags_;

        public Builder setDeliverTo(
                @Nullable final List<DeliveryTarget> deliverTo) {
            deliverTo_ = deliverTo;
            return this;
        }

        public Builder setFrom(
                final String from) {
            from_ = from;
            return this;
        }

        public Builder setTo(
                @Nullable final List<String> to) {
            to_ = to;
            return this;
        }

        public Builder setCc(
                @Nullable final List<String> cc) {
            cc_ = cc;
            return this;
        }

        public Builder setReplyTo(
                @Nullable final String replyTo) {
            replyTo_ = replyTo;
            return this;
        }

        public Builder setSubject(
                @Nullable final String subject) {
            subject_ = subject;
            return this;
        }

        public Builder setText(
                @Nullable final String text) {
            text_ = text;
            return this;
        }

        public Builder setHtml(
                @Nullable final String html) {
            html_ = html;
            return this;
        }

        public Builder setHeaders(
                @Nullable final Map<String, String> headers) {
            headers_ = headers;
            return this;
        }

        public Builder setAttachments(
                @Nullable final List<Attachment> attachments) {
            attachments_ = attachments;
            return this;
        }

        public Builder setFlags(
                @Nullable final List<String> flags) {
            flags_ = flags;
            return this;
        }

        public DeliverMessageRequest build() {
            return new DeliverMessageRequest(
                    deliverTo_,
                    from_,
                    to_,
                    cc_,
                    replyTo_,
                    subject_,
                    text_,
                    html_,
                    headers_,
                    attachments_,
                    flags_);
        }

    }

}
