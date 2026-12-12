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

package jasper.components.imap;

import jasper.exceptions.JasperException;
import org.apache.commons.configuration2.BaseHierarchicalConfiguration;
import org.apache.james.filesystem.api.FileSystem;
import org.apache.james.server.core.JamesServerResourceLoader;
import org.apache.james.server.core.filesystem.FileSystemImpl;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * JAMES servers are configured with Apache Commons Configuration, normally parsed from an XML
 * file such as {@code imapserver.xml}. This translates our HOCON settings into the same keys,
 * for the settings every listener shares: where it binds, its name, connection limits and TLS.
 * The IMAP and SMTP listeners all present the certificate configured under {@code jasper.imap.tls}.
 */
public final class JamesListenerConfiguration {

    private static final Pattern BIND_ADDRESS = Pattern.compile("^[^:\\s]+:\\d{1,5}$");

    /**
     * How a listener uses TLS. Maps onto JAMES's {@code <tls startTLS=".." socketTLS="..">}.
     */
    public enum TlsMode {
        NONE,
        STARTTLS,
        IMPLICIT
    }

    private JamesListenerConfiguration() {
    }

    /**
     * The configuration for one listener.
     *
     * @param jmxName names the listener's threads (and its JMX MBean, if it registers one), so
     *                it must be unique per listener
     */
    public static BaseHierarchicalConfiguration of(
            final ImapConfig imapConfig,
            final String jmxName,
            final List<String> bindAddresses,
            final TlsMode tlsMode) {
        bindAddresses.forEach(JamesListenerConfiguration::checkBindAddress);

        final BaseHierarchicalConfiguration config = new BaseHierarchicalConfiguration();
        config.addProperty("jmxName", jmxName);
        config.addProperty("bind", String.join(",", bindAddresses));
        config.addProperty("helloName", imapConfig.getHelloName());
        config.addProperty("helloName[@autodetect]", false);
        config.addProperty("connectionLimit", imapConfig.getConnectionLimit());
        config.addProperty("connectionLimitPerIP", imapConfig.getConnectionLimitPerIp());

        if (tlsMode != TlsMode.NONE) {
            config.addProperty("tls[@startTLS]", tlsMode == TlsMode.STARTTLS);
            config.addProperty("tls[@socketTLS]", tlsMode == TlsMode.IMPLICIT);
            // JAMES resolves these through its FileSystem; "file:///abs/path" is an absolute path.
            imapConfig.getTlsKeystore().ifPresent(keystore -> {
                config.addProperty("tls.keystore", toFileUrl(keystore));
                config.addProperty("tls.keystoreType", imapConfig.getTlsKeystoreType());
            });
            imapConfig.getTlsCertificates().ifPresent(certificates ->
                    config.addProperty("tls.certificates", toFileUrl(certificates)));
            imapConfig.getTlsPrivateKey().ifPresent(privateKey ->
                    config.addProperty("tls.privateKey", toFileUrl(privateKey)));
            imapConfig.getTlsPassword().ifPresent(password -> config.addProperty("tls.secret", password));
        }

        return config;
    }

    /**
     * JAMES splits each bind address on its colon and reads the port without checking, so a
     * missing port is an {@code ArrayIndexOutOfBoundsException} at startup, and an IPv6 literal
     * can't be written at all. Say what's wrong instead.
     */
    /* package */ static void checkBindAddress(
            final String bindAddress) {
        if (!BIND_ADDRESS.matcher(bindAddress).matches()) {
            throw new JasperException("Not a bind address: '" + bindAddress + "'. Expected host:port with an "
                    + "IPv4 address or a host name, e.g. 127.0.0.1:1143; IPv6 addresses aren't supported.");
        }
    }

    /**
     * The file system a listener resolves the TLS keystore / PEM files named in its config with.
     */
    public static FileSystem newFileSystem() {
        return new FileSystemImpl(new JamesServerResourceLoader(System.getProperty("user.dir")));
    }

    private static String toFileUrl(
            final Path absolutePath) {
        return FileSystem.FILE_PROTOCOL + absolutePath;
    }

}
