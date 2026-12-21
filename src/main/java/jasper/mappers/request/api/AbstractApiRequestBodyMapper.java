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

package jasper.mappers.request.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import curacao.mappers.request.types.body.AbstractInputStreamReaderRequestBodyMapper;
import jasper.exceptions.api.ApiBadRequestException;

import java.io.InputStreamReader;

/**
 * Binds a JSON request body to an API request entity for a controller argument annotated with
 * {@code @RequestBody}. Malformed JSON is a 400 that includes Jackson's reason, so a caller can
 * see which field it got wrong. Controllers never see a null body.
 */
public abstract class AbstractApiRequestBodyMapper<T> extends AbstractInputStreamReaderRequestBodyMapper<T> {

    private final Class<T> clazz_;

    private final ObjectMapper objectMapper_;

    protected AbstractApiRequestBodyMapper(
            final Class<T> clazz,
            final ObjectMapper objectMapper) {
        clazz_ = clazz;
        objectMapper_ = objectMapper;
    }

    @Override
    public final T resolveWithReader(
            final InputStreamReader reader) throws Exception {
        final T body;
        try {
            body = objectMapper_.readValue(reader, clazz_);
        } catch (final JsonProcessingException e) {
            throw new ApiBadRequestException("Failed to parse request JSON: " + e.getOriginalMessage(), e);
        }

        if (body == null) {
            // The JSON literal null.
            throw new ApiBadRequestException("Request body must be a JSON object.");
        }

        return body;
    }

}
