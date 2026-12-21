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

package jasper;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

/**
 * TLS from a PKCS12 keystore, as produced by {@code tools/generate-self-signed-cert.sh}.
 */
public final class KeystoreTlsEndToEndTest extends AbstractTlsEndToEndTest {

    private static final String KEYSTORE = "src/test/resources/tls/test-keystore.p12";
    private static final char[] KEYSTORE_PASSWORD = "changeit".toCharArray();

    public KeystoreTlsEndToEndTest() {
        super("jasper-test-tls-keystore.conf");
    }

    @Override
    protected X509Certificate getServerCertificate() throws Exception {
        final KeyStore keystore = KeyStore.getInstance("PKCS12");
        try (InputStream is = Files.newInputStream(Paths.get(KEYSTORE))) {
            keystore.load(is, KEYSTORE_PASSWORD);
        }

        final String alias = keystore.aliases().nextElement();
        return (X509Certificate) keystore.getCertificate(alias);
    }

}
