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

package jasper.components.profile;

import com.google.common.collect.ImmutableList;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.imap.ImapConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * The certificate a device has to be told to trust before it will talk TLS to this server: the
 * self-signed one in the configured chain, if there is one. That is the authority's certificate
 * when the chain was made by {@code tools/generate-self-signed-cert.sh} (or a private authority's
 * root when a PEM file includes it), or the server's own certificate when that is self-signed.
 * A chain that leads to a public authority (Let's Encrypt, say) normally has none in it, and
 * needs none: devices trust those already.
 *
 * <p>Read again whenever the configured file changes, so a renewed certificate is picked up
 * without a restart; otherwise remembered, since the profile route that asks needs no login and
 * opening a keystore takes its password and some work.
 */
@Component
public final class ServerCertificate {

    private static final Logger LOG = LoggerFactory.getLogger(ServerCertificate.class);

    private final ImapConfig imapConfig_;

    private final AtomicReference<Cached> cached_;

    /**
     * What was last read, and the state of the file it was read from.
     */
    private record Cached(
            Path file,
            FileTime modified,
            long size,
            Optional<byte[]> certificate) {

        Cached {
            checkNotNull(file, "file cannot be null.");
            checkNotNull(modified, "modified cannot be null.");
            checkNotNull(certificate, "certificate cannot be null.");
        }

    }

    @Injectable
    public ServerCertificate(
            final ImapConfig imapConfig) {
        cached_ = new AtomicReference<>();

        imapConfig_ = imapConfig;
    }

    /**
     * The self-signed certificate, DER encoded; empty when TLS is off, when the chain has none,
     * or when it couldn't be read (which is logged).
     */
    public Optional<byte[]> getSelfSigned() {
        final Optional<Path> file = imapConfig_.getTlsKeystore().or(imapConfig_::getTlsCertificates);
        if (!imapConfig_.isTlsEnabled() || file.isEmpty()) {
            return Optional.empty();
        }

        try {
            final FileTime modified = Files.getLastModifiedTime(file.get());
            final long size = Files.size(file.get());
            final Cached cached = cached_.get();
            if (cached != null && cached.file().equals(file.get()) && cached.modified().equals(modified)
                    && cached.size() == size) {
                return cached.certificate();
            }

            final Optional<byte[]> certificate = readSelfSigned(file.get());
            cached_.set(new Cached(file.get(), modified, size, certificate));
            return certificate;
        } catch (final IOException | GeneralSecurityException e) {
            LOG.warn("Failed to read the server's TLS certificate for a mail profile.", e);
            return Optional.empty();
        }
    }

    private Optional<byte[]> readSelfSigned(
            final Path file) throws IOException, GeneralSecurityException {
        for (final X509Certificate certificate : readChain(file)) {
            if (isSelfSigned(certificate)) {
                return Optional.of(certificate.getEncoded());
            }
        }

        return Optional.empty();
    }

    private List<X509Certificate> readChain(
            final Path file) throws IOException, GeneralSecurityException {
        if (imapConfig_.getTlsKeystore().isPresent()) {
            return readKeystore(file);
        }

        try (InputStream is = Files.newInputStream(file)) {
            return toX509(CertificateFactory.getInstance("X.509").generateCertificates(is));
        }
    }

    /**
     * The chain of the keystore's first private key entry. With one key entry, as the script
     * makes, that is the chain the listeners present; with several, Java picks one per
     * connection by key type, which may be another.
     */
    private List<X509Certificate> readKeystore(
            final Path keystore) throws IOException, GeneralSecurityException {
        final KeyStore store = KeyStore.getInstance(imapConfig_.getTlsKeystoreType());
        final char[] password = imapConfig_.getTlsPassword().map(String::toCharArray).orElse(null);
        try (InputStream is = Files.newInputStream(keystore)) {
            store.load(is, password);
        }

        for (final String alias : Collections.list(store.aliases())) {
            final Certificate[] chain = store.getCertificateChain(alias);
            if (store.isKeyEntry(alias) && chain != null) {
                return toX509(ImmutableList.copyOf(chain));
            }
        }

        return ImmutableList.of();
    }

    private static List<X509Certificate> toX509(
            final Iterable<? extends Certificate> certificates) {
        final ImmutableList.Builder<X509Certificate> x509 = ImmutableList.builder();
        for (final Certificate certificate : certificates) {
            if (certificate instanceof X509Certificate x509Certificate) {
                x509.add(x509Certificate);
            }
        }

        return x509.build();
    }

    /**
     * Issued by itself: the names match, and its own key made the signature.
     */
    private static boolean isSelfSigned(
            final X509Certificate certificate) {
        if (!certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) {
            return false;
        }

        try {
            certificate.verify(certificate.getPublicKey());
            return true;
        } catch (final GeneralSecurityException e) {
            return false;
        }
    }

}
