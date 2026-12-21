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

package jasper.components.imap;

import jasper.exceptions.JasperException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class JamesListenerConfigurationTest {

    @Test
    public void acceptsAnAddressOrHostNameWithAPortTest() {
        final List<String> valid = List.of("127.0.0.1:1143", "0.0.0.0:993", "mail.example.com:1587", "127.0.0.1:0");
        for (final String bindAddress : valid) {
            assertDoesNotThrow(() -> JamesListenerConfiguration.checkBindAddress(bindAddress), bindAddress);
        }
    }

    /**
     * Each of these would otherwise fail inside JAMES with an exception that doesn't say why.
     */
    @Test
    public void refusesWhatJamesCannotParseTest() {
        for (final String bindAddress : List.of("127.0.0.1", "1143", ":1143", "127.0.0.1:", "127.0.0.1:imap",
                "[::1]:1143", "::1:1143", "127.0.0.1: 1143", "")) {
            final JasperException e = assertThrows(JasperException.class,
                    () -> JamesListenerConfiguration.checkBindAddress(bindAddress), bindAddress);
            assertTrue(e.getMessage().contains("'" + bindAddress + "'"), e.getMessage());
        }
    }

}
