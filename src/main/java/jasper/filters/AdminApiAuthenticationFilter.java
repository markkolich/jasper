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

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.Multimap;
import curacao.annotations.Injectable;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.filters.CuracaoRequestFilter;
import jasper.components.admin.AdminAuthenticator;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiUnauthorizedException;

import java.util.Optional;

import static com.google.common.net.HttpHeaders.AUTHORIZATION;
import static com.google.common.net.HttpHeaders.WWW_AUTHENTICATE;

/**
 * Lets a request through only from an administrator, by HTTP Basic authentication: its
 * {@code Authorization} header holds the username and password of an enabled user with
 * {@code admin = true}. Anyone else gets a 401 that asks for them: the exception carries the
 * {@code WWW-Authenticate} challenge, which is what makes a browser prompt. It runs after {@link AllowedHostFilter}.
 *
 * <p>Remote Manager's page and every admin API controller get it from
 * {@code AbstractAdminController}. They share a realm, so a
 * browser that was let in to the page sends the same username and password with the page's API
 * requests without asking again. It runs before Curacao maps the route's arguments, so nothing
 * of a request (its body, say) is read for someone who isn't logged in. The administrator it let
 * in is left on the request's context, where a route that needs it takes it as an
 * {@code @Admin final User admin} argument.
 */
public final class AdminApiAuthenticationFilter implements CuracaoRequestFilter {

    /**
     * The {@link CuracaoContext} property the administrator is left under.
     */
    public static final String ADMIN_PROPERTY = AdminApiAuthenticationFilter.class.getName() + ".admin";

    /**
     * What a browser shows its username and password prompt for, and keeps them under. The
     * charset has it send names and passwords outside ASCII the way they are read here.
     */
    private static final String CHALLENGE = "Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\"";

    private static final Multimap<String, String> CHALLENGE_HEADERS =
            ImmutableListMultimap.of(WWW_AUTHENTICATE, CHALLENGE);

    private final AdminAuthenticator adminAuthenticator_;

    @Injectable
    public AdminApiAuthenticationFilter(
            final AdminAuthenticator adminAuthenticator) {
        adminAuthenticator_ = adminAuthenticator;
    }

    @Override
    public void filter(
            final CuracaoContext context) {
        final HttpRequest request = context.getRequest();
        final Optional<User> admin = adminAuthenticator_.authenticate(request.getHeader(AUTHORIZATION));
        if (admin.isEmpty()) {
            throw new ApiUnauthorizedException("Unauthorized", CHALLENGE_HEADERS);
        }

        context.setProperty(ADMIN_PROPERTY, admin.get());
    }

}
