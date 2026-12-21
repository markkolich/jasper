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

package jasper.controllers;

import curacao.annotations.Controller;
import jasper.filters.AllowedHostFilter;

/**
 * What every controller extends: each of its routes answers only a request addressed to an
 * allowed host ({@link AllowedHostFilter}), a 403 otherwise. Curacao runs this filter before those
 * of a subclass's {@code @Controller} and of a route's own, and a subclass can't drop it. A route
 * for administrators belongs in a subclass of {@link AbstractAdminController} instead.
 */
@Controller(filters = AllowedHostFilter.class)
public abstract class AbstractController {

    /**
     * A username as a path segment. It arrives percent-encoded; see {@code PathSegments.decode}.
     */
    protected static final String USERNAME_PATH = "(?<username>[^/]+)";

}
