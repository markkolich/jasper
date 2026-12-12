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

package jasper.components.smtp;

import com.google.common.collect.ImmutableSet;
import com.typesafe.config.Config;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.config.JasperConfig;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public final class JasperSmtpConfig implements SmtpConfig {

    private final Config config_;

    private final Set<String> localDomains_;

    @Injectable
    public JasperSmtpConfig(
            final JasperConfig jasperConfig) {
        config_ = jasperConfig.getJasperConfig().getConfig(SMTP_CONFIG_PATH);
        localDomains_ = config_.getStringList(LOCAL_DOMAINS_PROP).stream()
                .map(domain -> domain.toLowerCase(Locale.ROOT))
                .collect(ImmutableSet.toImmutableSet());
    }

    @Override
    public List<String> getBindAddresses() {
        return config_.getStringList(BIND_PROP);
    }

    @Override
    public List<String> getSmtpsBindAddresses() {
        return config_.getStringList(SMTPS_BIND_PROP);
    }

    @Override
    public Set<String> getLocalDomains() {
        return localDomains_;
    }

}
