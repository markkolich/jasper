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

package jasper.components.http;

import com.google.common.collect.ImmutableSet;
import com.google.common.net.HostAndPort;
import com.typesafe.config.Config;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.config.JasperConfig;

import java.util.Locale;
import java.util.Set;

@Component
public final class JasperHttpConfig implements HttpConfig {

    private final Set<String> allowedHosts_;

    /**
     * Reads every setting at once, so a mistake fails startup: each allowed host is kept as a
     * {@code Host} names it, so "[::1]" and "::1" are the same, and one that isn't a host at all
     * is refused.
     */
    @Injectable
    public JasperHttpConfig(
            final JasperConfig jasperConfig) {
        final Config jasper = jasperConfig.getJasperConfig();
        final Config config = jasper.getConfig(HTTP_CONFIG_PATH);
        allowedHosts_ = config.getStringList(ALLOWED_HOSTS_PROP).stream()
                .map(JasperHttpConfig::normalize)
                .collect(ImmutableSet.toImmutableSet());
    }

    @Override
    public Set<String> getAllowedHosts() {
        return allowedHosts_;
    }

    private static String normalize(
            final String allowedHost) {
        final HostAndPort hostAndPort = HostAndPort.fromString(allowedHost);
        final String host = hostAndPort.getHost();

        return host.toLowerCase(Locale.ROOT);
    }

}
