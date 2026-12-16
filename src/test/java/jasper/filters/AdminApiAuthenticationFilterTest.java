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

package jasper.filters;

import com.google.common.collect.ImmutableList;
import com.google.common.reflect.ClassPath;
import curacao.annotations.Route;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import jasper.annotations.Admin;
import jasper.components.admin.AdminAuthenticator;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiUnauthorizedException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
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
            assertEquals(401, e.getEntity().getStatus());
            final HttpResponse response = context.getResponse();
            Mockito.verify(response).addHeader("WWW-Authenticate",
                    "Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\"");
            Mockito.verify(context, Mockito.never()).setProperty(ArgumentMatchers.anyString(), ArgumentMatchers.any());
        }
    }

    /**
     * Nothing else checks the login: a route under {@code /api/v1/admin}, or Remote Manager's
     * page, without the filter would answer anyone, and a route that takes an {@code @Admin}
     * argument without it has nobody to be given. The filter comes after {@link AllowedHostFilter}, so a
     * page on another site can't even raise the login prompt. Finds the routes by reflection,
     * including any added since this test was written.
     */
    @Test
    public void everyAdministratorsRouteListsTheFilterTest() throws Exception {
        final ClassLoader classLoader = getClass().getClassLoader();
        int routes = 0;
        for (final ClassPath.ClassInfo info : ClassPath.from(classLoader)
                .getTopLevelClassesRecursive("jasper.controllers")) {
            for (final Method method : info.load().getDeclaredMethods()) {
                final Route route = method.getAnnotation(Route.class);
                if (route == null || !(route.value().contains("/admin/") || "Index".equals(info.getSimpleName())
                        || takesTheAdmin(method))) {
                    continue;
                }

                final List<Class<?>> filters = Arrays.asList(route.filters());
                assertEquals(ImmutableList.of(AllowedHostFilter.class, AdminApiAuthenticationFilter.class), filters,
                        method.toString());
                routes++;
            }
        }

        // The page, Dashboard's four, the profile, Accounts' six and Utilities' one: proof that
        // the search found them.
        assertEquals(13, routes);
    }

    private static boolean takesTheAdmin(
            final Method method) {
        for (final Parameter parameter : method.getParameters()) {
            if (parameter.isAnnotationPresent(Admin.class)) {
                return true;
            }
        }

        return false;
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
