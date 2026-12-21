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

package jasper.filters;

import com.google.common.net.HttpHeaders;
import com.google.common.net.MediaType;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.filters.CuracaoRequestFilter;
import jasper.exceptions.api.ApiException;

import javax.annotation.Nullable;

import static curacao.core.servlet.HttpStatus.SC_UNSUPPORTED_MEDIA_TYPE;

/**
 * Lets a POST through only if its body is declared as one media type (any parameters, such as a
 * charset): a 415 otherwise. On a route: {@code filters = JsonContentTypeFilter.class}, which runs
 * after its controller's filters, so someone not logged in gets their 401 first.
 *
 * <p>This is what keeps other web sites out. A page on another site, open in a browser on a
 * machine that can reach this API, may POST here without asking, but only as a form or as plain
 * text. Anything else, the browser first asks Jasper about, and Jasper never agrees. PUT and
 * DELETE need no such check: a browser asks before sending those cross-site at all. It runs before
 * Curacao maps the route's arguments, so a body sent as anything else is never read.
 */
public abstract class AbstractContentTypeFilter implements CuracaoRequestFilter {

    private final MediaType expected_;

    protected AbstractContentTypeFilter(
            final MediaType expected) {
        expected_ = expected.withoutParameters();
    }

    @Override
    public final void filter(
            final CuracaoContext context) {
        final HttpRequest request = context.getRequest();
        if (!is(request.getHeader(HttpHeaders.CONTENT_TYPE))) {
            throw new ApiException(SC_UNSUPPORTED_MEDIA_TYPE,
                    "Send the request body with Content-Type: " + expected_ + ".");
        }
    }

    private boolean is(
            @Nullable final String contentType) {
        if (contentType == null) {
            return false;
        }

        try {
            return MediaType.parse(contentType).withoutParameters().equals(expected_);
        } catch (final IllegalArgumentException e) {
            // Not a media type at all.
            return false;
        }
    }

}
