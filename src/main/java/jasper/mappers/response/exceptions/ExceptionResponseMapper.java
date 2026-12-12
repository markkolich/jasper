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

package jasper.mappers.response.exceptions;

import com.fasterxml.jackson.databind.ObjectMapper;
import curacao.annotations.Injectable;
import curacao.annotations.Mapper;
import curacao.core.servlet.AsyncContext;
import curacao.core.servlet.HttpResponse;
import curacao.exceptions.CuracaoException;
import curacao.mappers.response.AbstractControllerReturnTypeMapper;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.config.JasperConfig;
import jasper.entities.api.response.ApiResponseEntity;
import jasper.entities.api.response.v1.ApiErrorResponse;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.exceptions.delivery.UnknownMailboxException;
import jasper.exceptions.users.AccountValidationException;
import jasper.exceptions.users.UserNotFoundException;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;

import static curacao.core.servlet.HttpStatus.SC_BAD_REQUEST;
import static curacao.core.servlet.HttpStatus.SC_INTERNAL_SERVER_ERROR;
import static curacao.core.servlet.HttpStatus.SC_NOT_FOUND;

/**
 * Renders anything a controller throws as a JSON error body: {@code {"statusCode": 404,
 * "message": "Found no user: nobody"}}. An {@link ApiException} carries its own HTTP status; the
 * exceptions the services throw are given one here; anything else unexpected is logged (Curacao
 * otherwise swallows it at DEBUG) and returned as a 500 with a fixed message. In dev mode the
 * body has the exception's own message and its stack trace.
 */
@Mapper
public final class ExceptionResponseMapper extends AbstractControllerReturnTypeMapper<Exception> {

    private static final Logger LOG = LoggerFactory.getLogger(ExceptionResponseMapper.class);

    private final JasperConfig jasperConfig_;

    private final ObjectMapper objectMapper_;

    @Injectable
    public ExceptionResponseMapper(
            final JasperConfig jasperConfig,
            final JasperJacksonObjectMapper jasperJacksonObjectMapper) {
        jasperConfig_ = jasperConfig;
        objectMapper_ = jasperJacksonObjectMapper.getObjectMapper();
    }

    @Override
    public void render(
            final AsyncContext context,
            final HttpResponse response,
            @Nonnull final Exception exception) throws Exception {
        final int statusCode;
        String message = StringUtils.defaultIfBlank(exception.getMessage(), null);
        if (exception instanceof CuracaoException.WithStatus withStatus) {
            // Our ApiExceptions, and Curacao's own (e.g. a request body over its size limit).
            statusCode = withStatus.getEntity().getStatus();
        } else if (exception instanceof UserNotFoundException || exception instanceof UnknownMailboxException) {
            statusCode = SC_NOT_FOUND;
        } else if (exception instanceof AccountValidationException || exception instanceof InvalidMessageException) {
            statusCode = SC_BAD_REQUEST;
        } else {
            LOG.error("Unhandled exception while processing request.", exception);
            statusCode = SC_INTERNAL_SERVER_ERROR;
            // What went wrong inside is for the log, not for whoever sent the request.
            if (!jasperConfig_.isDevMode()) {
                message = "Something went wrong on the server; its log has the details.";
            }
        }

        final String stackTrace = (jasperConfig_.isDevMode())
                ? ExceptionUtils.getStackTrace(exception) : null;

        renderEntity(response, new ApiResponseEntity<>(objectMapper_, statusCode,
                new ApiErrorResponse(statusCode, message, stackTrace)));
    }

}
