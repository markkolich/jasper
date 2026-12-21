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

package jasper.mappers.response.exceptions;

import curacao.annotations.Injectable;
import curacao.annotations.Mapper;
import curacao.core.servlet.AsyncContext;
import curacao.core.servlet.HttpResponse;
import curacao.entities.ResponseEntity;
import curacao.exceptions.CuracaoException;
import curacao.jackson.mappers.AbstractJacksonReturnTypeMapper;
import jasper.components.JasperJacksonObjectMapper;
import jasper.components.config.JasperConfig;
import jasper.entities.api.response.v1.ApiErrorResponse;
import jasper.exceptions.api.ApiException;
import jasper.exceptions.delivery.InvalidMessageException;
import jasper.exceptions.delivery.UnknownMailboxException;
import jasper.exceptions.profile.NoOutgoingServerException;
import jasper.exceptions.users.AccountValidationException;
import jasper.exceptions.users.UserNotFoundException;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;

import static curacao.core.servlet.HttpStatus.SC_BAD_REQUEST;
import static curacao.core.servlet.HttpStatus.SC_CONFLICT;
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
public final class ExceptionResponseMapper extends AbstractJacksonReturnTypeMapper<Exception> {

    private static final Logger LOG = LoggerFactory.getLogger(ExceptionResponseMapper.class);

    private static final String UNEXPECTED_ERROR = "Something went wrong on the server; its log has the details.";

    private final JasperConfig jasperConfig_;

    @Injectable
    public ExceptionResponseMapper(
            final JasperConfig jasperConfig,
            final JasperJacksonObjectMapper jasperJacksonObjectMapper) {
        super(jasperJacksonObjectMapper.getObjectMapper());
        jasperConfig_ = jasperConfig;
    }

    @Override
    public void render(
            final AsyncContext context,
            final HttpResponse response,
            @Nonnull final Exception exception) throws Exception {
        final int statusCode = statusOf(exception);
        String message = StringUtils.defaultIfBlank(exception.getMessage(), null);
        if (isUnexpected(exception, statusCode)) {
            LOG.error("Unhandled exception while processing request.", exception);
            // What went wrong inside is for the log, not for whoever sent the request.
            if (!jasperConfig_.isDevMode()) {
                message = UNEXPECTED_ERROR;
            }
        }

        final String stackTrace = (jasperConfig_.isDevMode())
                ? ExceptionUtils.getStackTrace(exception) : null;

        // A WithStatus brings its own headers along with its status.
        final ResponseEntity.Builder builder = (exception instanceof CuracaoException.WithStatus withStatus)
                ? withStatus.toResponseEntity() : ResponseEntity.status(statusCode);
        final ApiErrorResponse error = new ApiErrorResponse(statusCode, message, stackTrace);

        renderJson(response, builder.body(error));
    }

    /**
     * The status an exception is sent with: its own for an {@link ApiException}, one given here
     * for the exceptions the services throw, and 500 for anything else.
     */
    private static int statusOf(
            final Exception exception) {
        if (exception instanceof CuracaoException.WithStatus withStatus) {
            // Our ApiExceptions, and Curacao's own (e.g. a request body over its size limit).
            return withStatus.getStatus();
        } else if (exception instanceof UserNotFoundException || exception instanceof UnknownMailboxException) {
            return SC_NOT_FOUND;
        } else if (exception instanceof AccountValidationException || exception instanceof InvalidMessageException) {
            return SC_BAD_REQUEST;
        } else if (exception instanceof NoOutgoingServerException) {
            return SC_CONFLICT;
        }

        return SC_INTERNAL_SERVER_ERROR;
    }

    /**
     * Whether it's none of the exceptions given a status above, only a 500 for being unknown.
     */
    private static boolean isUnexpected(
            final Exception exception,
            final int statusCode) {
        return !(exception instanceof CuracaoException.WithStatus) && statusCode == SC_INTERNAL_SERVER_ERROR;
    }

}
