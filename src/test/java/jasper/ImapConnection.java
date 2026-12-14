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

package jasper;

import com.google.common.collect.Lists;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A minimal line-oriented IMAP client for tests: send raw commands, read raw responses.
 * Deliberately dumb so tests show exactly what goes over the wire.
 */
public final class ImapConnection implements AutoCloseable {

    private static final String HOST = "127.0.0.1";
    private static final int SOCKET_TIMEOUT_MS = 10_000;

    private Socket socket_;
    private BufferedReader in_;
    private OutputStream out_;

    private final String greeting_;

    private ImapConnection(
            final Socket socket) throws IOException {
        attach(socket);
        greeting_ = in_.readLine();
    }

    /**
     * Connects to the standard listener in plain text.
     */
    public static ImapConnection plain(
            final int port) throws IOException {
        return new ImapConnection(new Socket(HOST, port));
    }

    /**
     * Connects to the implicit TLS (IMAPS) listener: TLS handshake first, then IMAP.
     */
    public static ImapConnection implicitTls(
            final int port,
            final SSLContext sslContext) throws IOException {
        final SSLSocket socket = (SSLSocket) sslContext.getSocketFactory().createSocket(HOST, port);
        verifyHostname(socket);
        socket.startHandshake();

        return new ImapConnection(socket);
    }

    public String getGreeting() {
        return greeting_;
    }

    public boolean isEncrypted() {
        return socket_ instanceof SSLSocket;
    }

    /**
     * Sends {@code <tag> <command>} and returns every response line up to and including the
     * tagged completion line ({@code <tag> OK|NO|BAD ...}).
     */
    public List<String> command(
            final String tag,
            final String command) throws IOException {
        send(tag + " " + command);
        return readUntil(line -> line.startsWith(tag + " "));
    }

    /**
     * Like {@link #command(String, String)}, but asserts the command completed with OK.
     */
    public List<String> ok(
            final String tag,
            final String command) throws IOException {
        final List<String> lines = command(tag, command);
        assertTrue(lines.getLast().startsWith(tag + " OK"), lines::toString);

        return lines;
    }

    /**
     * Issues STARTTLS and, on OK, performs the TLS handshake over the same TCP connection.
     */
    public void startTls(
            final SSLContext sslContext) throws IOException {
        ok("tls", "STARTTLS");
        final SSLSocket tlsSocket = (SSLSocket) sslContext.getSocketFactory()
                .createSocket(socket_, HOST, socket_.getPort(), true);
        verifyHostname(tlsSocket);
        tlsSocket.startHandshake();
        attach(tlsSocket);
    }

    public void send(
            final String line) throws IOException {
        out_.write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out_.flush();
    }

    public List<String> readUntil(
            final Predicate<String> last) throws IOException {
        final List<String> lines = Lists.newArrayList();
        String line;
        while ((line = in_.readLine()) != null) {
            lines.add(line);
            if (last.test(line)) {
                return lines;
            }
        }

        throw new IOException("Connection closed; read so far: " + lines);
    }

    @Override
    public void close() throws IOException {
        socket_.close();
    }

    private void attach(
            final Socket socket) throws IOException {
        socket.setSoTimeout(SOCKET_TIMEOUT_MS);
        socket_ = socket;
        in_ = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
        out_ = socket.getOutputStream();
    }

    /**
     * Turns on the same hostname check a browser does, so tests also prove the certificate's
     * subject alternative names cover the address being connected to.
     */
    private static void verifyHostname(
            final SSLSocket socket) {
        final SSLParameters parameters = socket.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        socket.setSSLParameters(parameters);
    }

}
