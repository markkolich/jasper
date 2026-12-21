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
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import jasper.components.admin.AdminAuthenticator;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiUnauthorizedException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class AdminApiAuthenticationFilterTest {

    private static final String ALICE_LOGIN = "Basic YWxpY2U6c2VjcmV0";

    private static final User ALICE = new User("alice", "hash", null, true, true, null, null, Instant.EPOCH);

    /**
     * An administrator is let through, and left on the context for the route.
     */
    @Test
    public void letsAnAdministratorThroughTest() {
        final CuracaoContext context = context(ALICE_LOGIN);

        filter().filter(context);

        Mockito.verify(context).setProperty(AdminApiAuthenticationFilter.ADMIN_PROPERTY, ALICE);
        final HttpResponse response = context.getResponse();
        Mockito.verifyNoInteractions(response);
    }

    /**
     * Anyone else gets a 401 that asks for a login, which is what makes a browser prompt, and
     * nothing is left on the context.
     */
    @Test
    public void refusesAnyoneElseTest() {
        for (final String authorization : Arrays.asList(null, "", "Basic Ym9iOnNlY3JldA==", "Bearer foobar")) {
            final CuracaoContext context = context(authorization);

            final ApiUnauthorizedException e = assertThrows(ApiUnauthorizedException.class,
                    () -> filter().filter(context), authorization);
            assertEquals(401, e.getStatus());
            assertEquals(ImmutableListMultimap.of("WWW-Authenticate",
                    "Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\""), e.getHeaders());
            Mockito.verifyNoInteractions(context.getResponse());
            Mockito.verify(context, Mockito.never()).setProperty(ArgumentMatchers.anyString(), ArgumentMatchers.any());
        }
    }

    private static AdminApiAuthenticationFilter filter() {
        final AdminAuthenticator adminAuthenticator = Mockito.mock(AdminAuthenticator.class);
        Mockito.when(adminAuthenticator.authenticate(ArgumentMatchers.any())).thenReturn(Optional.empty());
        Mockito.when(adminAuthenticator.authenticate(ALICE_LOGIN)).thenReturn(Optional.of(ALICE));

        return new AdminApiAuthenticationFilter(adminAuthenticator);
    }

    private static CuracaoContext context(
            final String authorization) {
        final HttpRequest request = Mockito.mock(HttpRequest.class);
        Mockito.when(request.getHeader("Authorization")).thenReturn(authorization);
        final HttpResponse response = Mockito.mock(HttpResponse.class);
        final CuracaoContext context = Mockito.mock(CuracaoContext.class);
        Mockito.when(context.getRequest()).thenReturn(request);
        Mockito.when(context.getResponse()).thenReturn(response);

        return context;
    }

}
