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

import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import curacao.entities.CuracaoEntity;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.admin.AdminAuthenticator;
import jasper.controllers.AbstractBasicAuthClosure;
import jasper.entities.api.response.v1.ApiErrorResponse;

import static curacao.core.servlet.HttpStatus.SC_UNAUTHORIZED;

/**
 * Shared plumbing for the admin API, {@code /api/v1/admin}: the JSON routes Remote Manager's
 * front end is drawn from and makes its changes through. Unlike the rest of the HTTP API, every
 * route here needs an administrator's username and password, sent with each request as HTTP
 * Basic authentication. A route does its work inside an {@link AbstractAdminApiClosure}.
 */
public abstract class AbstractAdminApiController extends AbstractApiController {

    /**
     * A username as a path segment. It arrives percent-encoded; see {@code PathSegments.decode}.
     */
    protected static final String USERNAME_SEGMENT = "(?<username>[^/]+)";

    private final AdminAuthenticator adminAuthenticator_;

    protected AbstractAdminApiController(
            final JasperJacksonObjectMapper jasperJacksonObjectMapper,
            final AdminAuthenticator adminAuthenticator) {
        super(jasperJacksonObjectMapper);
        adminAuthenticator_ = adminAuthenticator;
    }

    /**
     * An admin API route's work: an {@link AbstractBasicAuthClosure} whose 401 is a JSON error
     * like every other error of the API.
     */
    protected abstract class AbstractAdminApiClosure extends AbstractBasicAuthClosure<CuracaoEntity> {

        protected AbstractAdminApiClosure(
                final HttpRequest request,
                final HttpResponse response) {
            super(adminAuthenticator_, request, response);
        }

        @Override
        public final CuracaoEntity unauthorized() {
            return status(SC_UNAUTHORIZED, new ApiErrorResponse(SC_UNAUTHORIZED,
                    "Log in with the username and password of an account that has administrator rights.", null));
        }

    }

}
