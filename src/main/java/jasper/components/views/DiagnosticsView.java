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

package jasper.components.views;

import jasper.entities.api.response.ApiResponse;

import javax.annotation.Nullable;
import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * The diagnostics page: the running server's internals, totals across every mailbox, the
 * JVM, and every metric JAMES has recorded since startup.
 *
 * <p>Part of what Remote Manager shows, as JSON the Vue front end draws the page from; sizes and
 * times come formatted for display. Built by {@link Views}.
 */
public record DiagnosticsView(
        List<Row> server,
        List<Row> mail,
        List<Row> jvm,
        List<Metric> metrics) implements ApiResponse {

    public DiagnosticsView {
        checkNotNull(server, "server cannot be null.");
        checkNotNull(mail, "mail cannot be null.");
        checkNotNull(jvm, "jvm cannot be null.");
        checkNotNull(metrics, "metrics cannot be null.");
    }

    /**
     * One line of a diagnostics table.
     */
    public record Row(
            String label,
            String value) {

        public Row {
            checkNotNull(label, "label cannot be null.");
            checkNotNull(value, "value cannot be null.");
        }

    }

    /**
     * One metric from the registry JAMES writes to (timers per IMAP and SMTP command, and so on).
     *
     * <p>{@code type}: timer, meter, counter, histogram or gauge. {@code count}: how many times it
     * was recorded, or null for a gauge. {@code value}: the rest of what it measures, already
     * formatted (for a timer: mean, 99th percentile and slowest).
     */
    public record Metric(
            String name,
            String type,
            @Nullable Long count,
            String value) {

        public Metric {
            checkNotNull(name, "name cannot be null.");
            checkNotNull(type, "type cannot be null.");
            checkNotNull(value, "value cannot be null.");
        }

    }

}
