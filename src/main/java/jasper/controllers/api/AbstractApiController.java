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

package jasper.controllers.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.net.MediaType;
import jasper.components.JasperJacksonObjectMapper;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.exceptions.api.ApiException;

import javax.annotation.Nullable;

import static curacao.core.servlet.HttpStatus.SC_UNSUPPORTED_MEDIA_TYPE;

public abstract class AbstractApiController {

    /**
     * A username as a path segment. It arrives percent-encoded; see {@code PathSegments.decode}.
     */
    protected static final String USERNAME_SEGMENT = "(?<username>[^/]+)";

    protected final ObjectMapper objectMapper_;

    protected AbstractApiController(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper) {
        objectMapper_ = jasperJacksonObjectMapper.getObjectMapper();
    }

    protected final <T> ApiResponseEntity<T> ok(
            final T body) {
        return new ApiResponseEntity<>(objectMapper_, body);
    }

    protected final <T> ApiResponseEntity<T> status(
            final int status,
            final T body) {
        return new ApiResponseEntity<>(objectMapper_, status, body);
    }

    /**
     * For POST routes that take JSON: only {@code Content-Type: application/json}. See
     * {@link #requireContentType}.
     */
    protected static void requireJson(
            @Nullable final String contentType) {
        requireContentType(contentType, MediaType.JSON_UTF_8);
    }

    /**
     * Refuses a POST whose body isn't declared as the {@code expected} media type, with a 415.
     *
     * <p>This is what keeps other web sites out. A page on another site, open in a browser on a
     * machine that can reach this API, may POST here without asking, but only as a form or as
     * plain text. Anything else, the browser first asks Jasper about, and Jasper never agrees.
     * PUT and DELETE need no such check: a browser asks before sending those cross-site at all.
     */
    protected static void requireContentType(
            @Nullable final String contentType,
            final MediaType expected) {
        if (!is(contentType, expected)) {
            throw new ApiException(SC_UNSUPPORTED_MEDIA_TYPE,
                    "Send the request body with Content-Type: " + expected.withoutParameters() + ".");
        }
    }

    private static boolean is(
            @Nullable final String contentType,
            final MediaType expected) {
        if (contentType == null) {
            return false;
        }

        try {
            return MediaType.parse(contentType).withoutParameters().equals(expected.withoutParameters());
        } catch (final IllegalArgumentException e) {
            // Not a media type at all.
            return false;
        }
    }

}
