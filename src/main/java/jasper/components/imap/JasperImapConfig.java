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

import com.google.common.collect.ImmutableList;
import com.typesafe.config.Config;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.config.JasperConfig;
import jasper.exceptions.JasperException;
import org.apache.commons.lang3.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Reads {@code jasper.imap} and validates it at startup, so a TLS misconfiguration fails
 * fast with a readable message instead of surfacing later as a failed handshake.
 */
@Component
public final class JasperImapConfig implements ImapConfig {

    private static final String HOME_DIRECTORY_PREFIX = "~/";

    private final Config config_;

    @Injectable
    public JasperImapConfig(
            final JasperConfig jasperConfig) {
        config_ = jasperConfig.getJasperConfig().getConfig(IMAP_CONFIG_PATH);
        validate();
    }

    @Override
    public List<String> getBindAddresses() {
        return config_.getStringList(BIND_PROP);
    }

    @Override
    public List<String> getImapsBindAddresses() {
        return config_.getStringList(IMAPS_BIND_PROP);
    }

    @Override
    public String getHelloName() {
        return config_.getString(HELLO_NAME_PROP);
    }

    @Override
    public boolean isSslRequired() {
        return config_.getBoolean(REQUIRE_SSL_PROP);
    }

    @Override
    public int getConnectionLimit() {
        return config_.getInt(CONNECTION_LIMIT_PROP);
    }

    @Override
    public int getConnectionLimitPerIp() {
        return config_.getInt(CONNECTION_LIMIT_PER_IP_PROP);
    }

    // TLS

    @Override
    public boolean isTlsEnabled() {
        return config_.getBoolean(TLS_ENABLED_PROP);
    }

    @Override
    public Optional<Path> getTlsKeystore() {
        return getPath(TLS_KEYSTORE_PROP);
    }

    @Override
    public String getTlsKeystoreType() {
        return config_.getString(TLS_KEYSTORE_TYPE_PROP);
    }

    @Override
    public Optional<Path> getTlsCertificates() {
        return getPath(TLS_CERTIFICATES_PROP);
    }

    @Override
    public Optional<Path> getTlsPrivateKey() {
        return getPath(TLS_PRIVATE_KEY_PROP);
    }

    @Override
    public Optional<String> getTlsPassword() {
        return getString(TLS_PASSWORD_PROP);
    }

    private void validate() {
        if (isSslRequired() && !isTlsEnabled()) {
            throw new JasperException("'jasper.imap.require-ssl' is true but TLS is not enabled; "
                    + "nobody would be able to log in. Enable 'jasper.imap.tls' or set require-ssl = false.");
        }

        if (!isTlsEnabled()) {
            return;
        }

        final boolean hasKeystore = getTlsKeystore().isPresent();
        final boolean hasPem = getTlsCertificates().isPresent() || getTlsPrivateKey().isPresent();
        if (hasKeystore == hasPem) {
            throw new JasperException("TLS is enabled: configure exactly one of 'tls.keystore', or "
                    + "'tls.certificates' + 'tls.private-key'.");
        }

        if (hasPem && (getTlsCertificates().isEmpty() || getTlsPrivateKey().isEmpty())) {
            throw new JasperException("TLS with PEM files needs both 'tls.certificates' and 'tls.private-key'.");
        }

        for (final Path path : Stream.of(getTlsKeystore(), getTlsCertificates(), getTlsPrivateKey())
                .flatMap(Optional::stream)
                .collect(ImmutableList.toImmutableList())) {
            if (!Files.isReadable(path)) {
                throw new JasperException("TLS file does not exist or is not readable: " + path);
            }
        }
    }

    private Optional<String> getString(
            final String path) {
        if (!config_.hasPath(path)) {
            return Optional.empty();
        }

        return Optional.of(config_.getString(path))
                .filter(StringUtils::isNotBlank);
    }

    /**
     * Resolves a configured file path to an absolute one, expanding a leading {@code ~/}.
     * Relative paths are relative to the working directory the server was started from.
     */
    private Optional<Path> getPath(
            final String path) {
        return getString(path).map(p -> {
            final String expanded = p.startsWith(HOME_DIRECTORY_PREFIX)
                    ? System.getProperty("user.home") + p.substring(1)
                    : p;
            return Paths.get(expanded).toAbsolutePath().normalize();
        });
    }

}
