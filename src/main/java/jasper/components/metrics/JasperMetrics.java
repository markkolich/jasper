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

package jasper.components.metrics;

import com.codahale.metrics.MetricRegistry;
import curacao.annotations.Component;
import org.apache.james.metrics.api.GaugeRegistry;
import org.apache.james.metrics.api.MetricFactory;
import org.apache.james.metrics.dropwizard.DropWizardGaugeRegistry;
import org.apache.james.metrics.dropwizard.DropWizardMetricFactory;

/**
 * A single Dropwizard {@link MetricRegistry} shared by everything JAMES measures: per-command
 * IMAP timers, connection counts, mailbox operations, and so on.
 */
@Component
public final class JasperMetrics {

    private final MetricRegistry registry_;

    private final MetricFactory metricFactory_;
    private final GaugeRegistry gaugeRegistry_;

    public JasperMetrics() {
        registry_ = new MetricRegistry();
        // Note: DropWizardMetricFactory.start() is intentionally never called; it only
        // starts a JMX reporter, which isn't wanted here.
        metricFactory_ = new DropWizardMetricFactory(registry_);
        gaugeRegistry_ = new DropWizardGaugeRegistry(registry_);
    }

    public MetricRegistry getRegistry() {
        return registry_;
    }

    public MetricFactory getMetricFactory() {
        return metricFactory_;
    }

    public GaugeRegistry getGaugeRegistry() {
        return gaugeRegistry_;
    }

}
