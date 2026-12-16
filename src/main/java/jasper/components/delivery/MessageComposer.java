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

package jasper.components.delivery;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.imap.ImapConfig;
import jasper.entities.api.request.v1.DeliverMessageRequest;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.util.JasperVersion;
import org.apache.commons.lang3.StringUtils;
import org.apache.james.mime4j.codec.EncoderUtil;
import org.apache.james.mime4j.dom.Message;
import org.apache.james.mime4j.dom.Multipart;
import org.apache.james.mime4j.dom.address.Address;
import org.apache.james.mime4j.dom.address.Mailbox;
import org.apache.james.mime4j.field.address.DefaultAddressParser;
import org.apache.james.mime4j.field.address.ParseException;
import org.apache.james.mime4j.message.BodyPartBuilder;
import org.apache.james.mime4j.message.MultipartBuilder;
import org.apache.james.mime4j.stream.RawField;

import javax.annotation.Nullable;
import java.io.IOException;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Composes a MIME message (RFC 5322 + MIME) from a {@link DeliverMessageRequest}, using
 * Apache mime4j, which JAMES already uses to parse messages.
 *
 * <p>The body is {@code text/plain}, {@code text/html}, or {@code multipart/alternative} when
 * both are given, wrapped in {@code multipart/mixed} when there are attachments. Text is
 * UTF-8, quoted-printable; attachments are base64. {@code Date} and {@code Message-ID} are
 * generated, but can be overridden through {@code headers}.
 */
@Component
public final class MessageComposer {

    private static final String QUOTED_PRINTABLE = "quoted-printable";
    private static final String BASE64 = "base64";
    private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";

    /**
     * Headers the composer writes from dedicated request fields, or that describe the MIME
     * structure; setting them through {@code headers} would contradict the message.
     */
    private static final Set<String> MANAGED_HEADERS = ImmutableSet.of("from", "to", "cc", "bcc", "reply-to", "subject",
            "mime-version");
    private static final String MANAGED_HEADER_PREFIX = "content-";

    /**
     * RFC 5322 field name: printable US-ASCII except colon.
     */
    private static final Pattern HEADER_NAME = Pattern.compile("^[\\x21-\\x39\\x3B-\\x7E]+$");

    /**
     * A bare MIME type ({@code type/subtype}) without parameters.
     */
    private static final Pattern CONTENT_TYPE = Pattern.compile("^[\\w!#$&^.+\\-]+/[\\w!#$&^.+\\-]+$");

    /**
     * A filename that can go in a plain quoted {@code filename="..."} parameter as-is.
     */
    private static final Pattern PLAIN_FILENAME = Pattern.compile("^[\\x20-\\x7E&&[^\"\\\\]]+$");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static final Pattern LINE_BREAK = Pattern.compile("\r\n|\r|\n");

    private static final String X_MAILER = "X-Mailer";

    private final String messageIdDomain_;

    @Injectable
    public MessageComposer(
            final ImapConfig imapConfig) {
        messageIdDomain_ = imapConfig.getHelloName();
    }

    public Message compose(
            final DeliverMessageRequest request) {
        try {
            final Message.Builder message = Message.Builder.of();
            message.setFrom(parseMailbox("from", request.from()));
            final List<Address> to = parseAddressList("to", request.to());
            if (!to.isEmpty()) {
                message.setTo(to);
            }

            final List<Address> cc = parseAddressList("cc", request.cc());
            if (!cc.isEmpty()) {
                message.setCc(cc);
            }

            final List<Address> replyTo = parseAddressList("replyTo",
                    (request.replyTo() == null) ? null : ImmutableList.of(request.replyTo()));
            if (!replyTo.isEmpty()) {
                message.setReplyTo(replyTo);
            }

            if (request.subject() != null) {
                message.setSubject(requireSingleLine("subject", request.subject()));
            }

            message.setDate(new Date());
            message.generateMessageId(messageIdDomain_);
            message.setField(new RawField(X_MAILER, JasperVersion.describe()));

            final List<DeliverMessageRequest.Attachment> attachments =
                    Objects.requireNonNullElse(request.attachments(), ImmutableList.of());
            // RFC 5322 lines end in CRLF; JSON callers mostly send "\n" (mime4j writes it as-is).
            final String text = toCrlf(request.text());
            final String html = toCrlf(request.html());
            if (attachments.isEmpty()) {
                setBody(message, text, html);
            } else {
                final MultipartBuilder mixed = MultipartBuilder.create("mixed");
                if (text != null || html != null) {
                    final BodyPartBuilder content = BodyPartBuilder.create();
                    setBody(content, text, html);
                    mixed.addBodyPart(content);
                }

                for (final DeliverMessageRequest.Attachment attachment : attachments) {
                    mixed.addBodyPart(attachmentPart(attachment));
                }

                message.setBody(mixed.build());
            }

            // Last, so that Date, Message-ID and X-Mailer (and only those, of the generated
            // headers) can be overridden by the caller.
            for (final Map.Entry<String, String> header
                    : Objects.requireNonNullElse(request.headers(), Map.<String, String>of()).entrySet()) {
                message.setField(toField(header.getKey(), header.getValue()));
            }

            return message.build();
        } catch (final IOException e) {
            // Thrown by mime4j's body factories, which only buffer in memory here.
            throw new IllegalStateException("Failed to compose message.", e);
        }
    }

    /**
     * Sets {@code text/plain}, {@code text/html}, or {@code multipart/alternative} with both
     * (plain text first: clients show the last alternative they support). Neither gives an
     * empty text body.
     */
    private static void setBody(
            final Message.Builder entity,
            @Nullable final String text,
            @Nullable final String html) throws IOException {
        if (text != null && html != null) {
            entity.setBody(alternative(text, html));
        } else if (html != null) {
            entity.setBody(html, "html", StandardCharsets.UTF_8).setContentTransferEncoding(QUOTED_PRINTABLE);
        } else {
            entity.setBody(StringUtils.defaultString(text), "plain", StandardCharsets.UTF_8)
                    .setContentTransferEncoding(QUOTED_PRINTABLE);
        }
    }

    private static void setBody(
            final BodyPartBuilder entity,
            @Nullable final String text,
            @Nullable final String html) throws IOException {
        if (text != null && html != null) {
            entity.setBody(alternative(text, html));
        } else if (html != null) {
            entity.setBody(html, "html", StandardCharsets.UTF_8).setContentTransferEncoding(QUOTED_PRINTABLE);
        } else {
            entity.setBody(StringUtils.defaultString(text), "plain", StandardCharsets.UTF_8)
                    .setContentTransferEncoding(QUOTED_PRINTABLE);
        }
    }

    @Nullable
    private static String toCrlf(
            @Nullable final String value) {
        return (value == null) ? null : LINE_BREAK.matcher(value).replaceAll("\r\n");
    }

    private static Multipart alternative(
            final String text,
            final String html) throws IOException {
        final BodyPartBuilder textPart = BodyPartBuilder.create()
                .setBody(text, "plain", StandardCharsets.UTF_8)
                .setContentTransferEncoding(QUOTED_PRINTABLE);
        final BodyPartBuilder htmlPart = BodyPartBuilder.create()
                .setBody(html, "html", StandardCharsets.UTF_8)
                .setContentTransferEncoding(QUOTED_PRINTABLE);

        return MultipartBuilder.create("alternative")
                .addBodyPart(textPart)
                .addBodyPart(htmlPart)
                .build();
    }

    private static BodyPartBuilder attachmentPart(
            final DeliverMessageRequest.Attachment attachment) throws IOException {
        final String filename = requireSingleLine("attachment filename", attachment.filename());
        if (StringUtils.isBlank(filename)) {
            throw new InvalidMessageException("Every attachment needs a 'filename'.");
        }

        final String contentType;
        if (attachment.contentType() != null) {
            contentType = attachment.contentType().trim();
            if (!CONTENT_TYPE.matcher(contentType).matches()) {
                throw new InvalidMessageException("Attachment '" + filename + "' has an invalid 'contentType' "
                        + "(expected type/subtype, e.g. application/pdf): " + contentType);
            }
        } else {
            contentType = Objects.requireNonNullElse(URLConnection.guessContentTypeFromName(filename),
                    DEFAULT_CONTENT_TYPE);
        }

        final byte[] content;
        try {
            // Line breaks (as written by `base64` on the command line) are allowed; anything else
            // outside the base64 alphabet is an error. (The JDK's MIME decoder would skip it.)
            content = Base64.getDecoder().decode(WHITESPACE.matcher(StringUtils.defaultString(attachment.content()))
                    .replaceAll(""));
        } catch (final IllegalArgumentException e) {
            throw new InvalidMessageException("Attachment '" + filename + "' 'content' is not valid base64.", e);
        }

        // A non-ASCII filename is RFC 2047 encoded inside the quoted parameter, as Gmail and
        // Outlook send it. (Either way, JAMES's BODYSTRUCTURE replaces non-ASCII characters in
        // it with '?'; clients that read the part's own headers get the real name.)
        return BodyPartBuilder.create()
                .setBody(content, contentType)
                .setContentTransferEncoding(BASE64)
                .setContentDisposition("attachment", PLAIN_FILENAME.matcher(filename).matches()
                        ? filename : EncoderUtil.encodeEncodedWord(filename, EncoderUtil.Usage.WORD_ENTITY));
    }

    private static RawField toField(
            final String name,
            @Nullable final String value) {
        if (name == null || !HEADER_NAME.matcher(name).matches()) {
            throw new InvalidMessageException("Invalid header name: " + name);
        }

        final String lowerCaseName = name.toLowerCase(Locale.ROOT);
        if (MANAGED_HEADERS.contains(lowerCaseName) || lowerCaseName.startsWith(MANAGED_HEADER_PREFIX)) {
            throw new InvalidMessageException("Header '" + name + "' can't be set through 'headers'; "
                    + "use the dedicated field (from, to, cc, replyTo, subject) or let the server write it.");
        }

        final String singleLine = requireSingleLine("header '" + name + "'", StringUtils.defaultString(value));
        // RFC 2047 encode non-ASCII values; the offset accounts for "Name: " on the same line.
        return new RawField(name, EncoderUtil.encodeIfNecessary(singleLine, EncoderUtil.Usage.TEXT_TOKEN,
                name.length() + 2));
    }

    private static Mailbox parseMailbox(
            final String field,
            @Nullable final String value) {
        if (StringUtils.isBlank(value)) {
            throw new InvalidMessageException("'" + field + "' is required, e.g. \"Home Assistant <ha@home.lan>\".");
        }

        try {
            return DefaultAddressParser.DEFAULT.parseMailbox(requireSingleLine(field, value));
        } catch (final ParseException e) {
            throw new InvalidMessageException("Invalid '" + field + "' address: " + value, e);
        }
    }

    private static List<Address> parseAddressList(
            final String field,
            @Nullable final List<String> values) {
        if (values == null || values.isEmpty()) {
            return ImmutableList.of();
        }

        // Each element may itself be a comma separated list; parse them all as one list.
        final String joined = String.join(", ", values);
        try {
            return DefaultAddressParser.DEFAULT.parseAddressList(requireSingleLine(field, joined));
        } catch (final ParseException e) {
            throw new InvalidMessageException("Invalid '" + field + "' address: " + joined, e);
        }
    }

    /**
     * Rejects line breaks in anything that becomes a header, which would otherwise end the
     * header early and inject arbitrary headers (or a body) into the message.
     */
    private static String requireSingleLine(
            final String field,
            final String value) {
        if (StringUtils.containsAny(value, '\r', '\n')) {
            throw new InvalidMessageException("'" + field + "' must not contain line breaks.");
        }

        return value;
    }

}
