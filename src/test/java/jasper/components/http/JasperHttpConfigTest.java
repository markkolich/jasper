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
import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import jasper.components.config.JasperConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class JasperHttpConfigTest {

    /**
     * Each entry is spelled as a {@code Host} spells it, without a port and in lower case.
     */
    @Test
    public void normalizesAllowedHostsTest() {
        final HttpConfig config = config("[\"LocalHost\", \"127.0.0.1\", \"[::1]\", \"Foobar.Example:8080\"]");

        assertEquals(ImmutableSet.of("localhost", "127.0.0.1", "::1", "foobar.example"), config.getAllowedHosts());
    }

    @Test
    public void refusesAnEntryThatIsNotAHostTest() {
        assertThrows(IllegalArgumentException.class, () -> config("[\"[::1\"]"));
    }

    private static HttpConfig config(
            final String allowedHosts) {
        final Config config = ConfigFactory.parseString("http { allowed-hosts = " + allowedHosts + " }");
        final JasperConfig jasperConfig = Mockito.mock(JasperConfig.class);
        Mockito.when(jasperConfig.getJasperConfig()).thenReturn(config);

        return new JasperHttpConfig(jasperConfig);
    }

}
