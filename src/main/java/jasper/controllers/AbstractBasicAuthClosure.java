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

package jasper.controllers;

import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import jasper.components.admin.AdminAuthenticator;
import jasper.entities.users.User;

import java.util.Optional;

import static com.google.common.net.HttpHeaders.AUTHORIZATION;
import static com.google.common.net.HttpHeaders.WWW_AUTHENTICATE;

/**
 * Work done only for a request from an administrator, by HTTP Basic authentication:
 * {@link #execute} returns what {@link #authorized} does when the request's
 * {@code Authorization} header holds the username and password of an enabled user with
 * {@code admin = true}, and otherwise what {@link #unauthorized} does, having first asked for
 * them ({@code WWW-Authenticate}), which is what makes a browser prompt.
 *
 * <p>Remote Manager's page ({@code Index}) and every route of the admin API run inside one of
 * these. They share a realm, so a browser that was let in to the page sends the same username
 * and password with the page's API requests without asking again.
 *
 * <p>{@code T}: what the route returns.
 */
public abstract class AbstractBasicAuthClosure<T> {

    /**
     * What a browser shows its username and password prompt for, and keeps them under. The
     * charset has it send names and passwords outside ASCII the way they are read here.
     */
    private static final String CHALLENGE = "Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\"";

    private final AdminAuthenticator adminAuthenticator_;

    private final HttpRequest request_;
    private final HttpResponse response_;

    protected AbstractBasicAuthClosure(
            final AdminAuthenticator adminAuthenticator,
            final HttpRequest request,
            final HttpResponse response) {
        adminAuthenticator_ = adminAuthenticator;
        request_ = request;
        response_ = response;
    }

    /**
     * The route's work.
     *
     * <p>{@code admin}: the administrator the request is from.
     */
    public abstract T authorized(
            final User admin) throws Exception;

    /**
     * The body of the 401, which a person sees only after cancelling the browser's prompt.
     */
    public abstract T unauthorized();

    public final T execute() throws Exception {
        final String authorization = request_.getHeader(AUTHORIZATION);
        final Optional<User> admin = adminAuthenticator_.authenticate(authorization);
        if (admin.isEmpty()) {
            response_.addHeader(WWW_AUTHENTICATE, CHALLENGE);
            return unauthorized();
        }

        return authorized(admin.get());
    }

}
