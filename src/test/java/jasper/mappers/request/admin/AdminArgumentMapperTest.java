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

package jasper.mappers.request.admin;

import curacao.annotations.parameters.Path;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import jasper.annotations.Admin;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiUnauthorizedException;
import jasper.filters.AdminApiAuthenticationFilter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class AdminArgumentMapperTest {

    private static final User ALICE = new User("alice", "hash", null, true, true, null, null, Instant.EPOCH);

    @Test
    public void givesTheAdministratorTheFilterLetInTest() throws Exception {
        final CuracaoContext context = context(ALICE);

        assertSame(ALICE, new AdminArgumentMapper().resolve(annotation("admin"), context));
    }

    /**
     * A {@code User} that isn't marked {@code @Admin} (the account a route acts on, say) is never
     * given the administrator, with another annotation or none.
     */
    @Test
    public void leavesAnyOtherUserAloneTest() throws Exception {
        final CuracaoContext context = context(ALICE);

        assertNull(new AdminArgumentMapper().resolve(null, context));
        assertNull(new AdminArgumentMapper().resolve(annotation("other"), context));
    }

    /**
     * A route that takes an {@code @Admin} without listing the filter answers 401, rather than run
     * for nobody.
     */
    @Test
    public void failsWithoutTheFilterTest() throws Exception {
        final CuracaoContext context = context(null);
        final Annotation admin = annotation("admin");

        assertThrows(ApiUnauthorizedException.class, () -> new AdminArgumentMapper().resolve(admin, context));
    }

    /**
     * The first annotation on the {@code User} parameter of one of the routes below, as Curacao
     * hands it to the mapper.
     */
    private static Annotation annotation(
            final String route) throws Exception {
        final Method method = AdminArgumentMapperTest.class.getDeclaredMethod(route, User.class);
        final Annotation[][] annotations = method.getParameterAnnotations();

        return annotations[0][0];
    }

    private static CuracaoContext context(
            final User admin) {
        final HttpRequest request = Mockito.mock(HttpRequest.class);
        final CuracaoContext context = Mockito.mock(CuracaoContext.class);
        Mockito.when(context.getRequest()).thenReturn(request);
        Mockito.when(context.getProperty(AdminApiAuthenticationFilter.ADMIN_PROPERTY)).thenReturn(admin);

        return context;
    }

    @SuppressWarnings("unused")
    private static void admin(
            @Admin final User user) {
    }

    @SuppressWarnings("unused")
    private static void other(
            @Path("username") final User user) {
    }

}
