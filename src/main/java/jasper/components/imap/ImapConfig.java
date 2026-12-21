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

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Settings for the IMAP listeners, read from {@code jasper.imap}.
 *
 * <p>There are up to two listeners:
 * <ul>
 *   <li>{@link #getBindAddresses()}: the standard IMAP port (normally 143). Starts out in
 *   plain text; when TLS is enabled it offers STARTTLS so clients can upgrade in place.</li>
 *   <li>{@link #getImapsBindAddresses()}: "implicit TLS" a.k.a. IMAPS (normally 993), where the
 *   TLS handshake happens before any IMAP is spoken. Only started when TLS is enabled.</li>
 * </ul>
 */
public interface ImapConfig {

    String IMAP_CONFIG_PATH = "imap";

    String BIND_PROP = "bind";
    String IMAPS_BIND_PROP = "imaps-bind";
    String HELLO_NAME_PROP = "hello-name";
    String REQUIRE_SSL_PROP = "require-ssl";
    String CONNECTION_LIMIT_PROP = "connection-limit";
    String CONNECTION_LIMIT_PER_IP_PROP = "connection-limit-per-ip";

    String TLS_ENABLED_PROP = "tls.enabled";
    String TLS_KEYSTORE_PROP = "tls.keystore";
    String TLS_KEYSTORE_TYPE_PROP = "tls.keystore-type";
    String TLS_CERTIFICATES_PROP = "tls.certificates";
    String TLS_PRIVATE_KEY_PROP = "tls.private-key";
    String TLS_PASSWORD_PROP = "tls.password";

    /**
     * One or more {@code host:port} pairs for the plain text (+ STARTTLS) listener.
     */
    List<String> getBindAddresses();

    /**
     * One or more {@code host:port} pairs for the implicit TLS (IMAPS) listener; empty for none.
     */
    List<String> getImapsBindAddresses();

    /**
     * The server name announced in the IMAP greeting.
     * {@code * OK JAMES IMAP4rev1 Server <name> is ready.}
     */
    String getHelloName();

    /**
     * When true, LOGIN and AUTHENTICATE PLAIN are refused until the connection is encrypted.
     */
    boolean isSslRequired();

    int getConnectionLimit();

    int getConnectionLimitPerIp();

    // TLS

    boolean isTlsEnabled();

    /**
     * A PKCS12 or JKS keystore holding the server's private key and certificate chain.
     * Mutually exclusive with {@link #getTlsCertificates()} + {@link #getTlsPrivateKey()}.
     */
    Optional<Path> getTlsKeystore();

    String getTlsKeystoreType();

    /**
     * A PEM file with the server certificate followed by any intermediates (e.g. Let's
     * Encrypt's {@code fullchain.pem}).
     */
    Optional<Path> getTlsCertificates();

    /**
     * A PEM private key (e.g. Let's Encrypt's {@code privkey.pem}).
     */
    Optional<Path> getTlsPrivateKey();

    /**
     * The keystore password, or the passphrase of an encrypted PEM private key.
     */
    Optional<String> getTlsPassword();

}
