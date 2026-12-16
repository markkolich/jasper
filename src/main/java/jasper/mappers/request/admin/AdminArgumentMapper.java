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

package jasper.mappers.request.admin;

import curacao.annotations.Mapper;
import curacao.context.CuracaoContext;
import curacao.core.servlet.HttpRequest;
import curacao.mappers.request.AbstractControllerArgumentMapper;
import jasper.annotations.Admin;
import jasper.entities.users.User;
import jasper.exceptions.api.ApiUnauthorizedException;
import jasper.filters.AdminApiAuthenticationFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.lang.annotation.Annotation;

/**
 * A route's {@link Admin} {@link User} argument: the administrator
 * {@link AdminApiAuthenticationFilter} let in. A {@code User} without {@link Admin} is left alone
 * (null), so it is never given the administrator by mistake. A route that takes an {@link Admin}
 * without listing that filter has nobody to be given, and answers 401 instead of running.
 */
@Mapper
public final class AdminArgumentMapper extends AbstractControllerArgumentMapper<User> {

    private static final Logger LOG = LoggerFactory.getLogger(AdminArgumentMapper.class);

    @Nullable
    @Override
    public User resolve(
            @Nullable final Annotation annotation,
            final CuracaoContext context) {
        if (!(annotation instanceof Admin)) {
            return null;
        }

        final User admin = context.getProperty(AdminApiAuthenticationFilter.ADMIN_PROPERTY);
        if (admin == null) {
            final HttpRequest request = context.getRequest();
            LOG.warn("Route for {} {} takes an @Admin argument but doesn't list {}: answering 401.",
                    request.getMethod(), request.getRequestURI(), AdminApiAuthenticationFilter.class.getSimpleName());
            throw new ApiUnauthorizedException("Unauthorized");
        }

        return admin;
    }

}
