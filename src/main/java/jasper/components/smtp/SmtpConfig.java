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

import java.util.List;
import java.util.Set;

/**
 * Settings for the mail submission (SMTP) listeners, read from {@code jasper.smtp}.
 *
 * <p>There are up to two listeners, mirroring IMAP's:
 * <ul>
 *   <li>{@link #getBindAddresses()}: the submission port (normally 587). Starts out in plain
 *   text; when TLS is enabled it offers STARTTLS.</li>
 *   <li>{@link #getSmtpsBindAddresses()}: implicit TLS (normally 465). Only started when TLS is
 *   enabled.</li>
 * </ul>
 *
 * <p>TLS itself, the hello name, the connection limits and {@code require-ssl} are shared with
 * IMAP and configured under {@code jasper.imap}.
 */
public interface SmtpConfig {

    String SMTP_CONFIG_PATH = "smtp";

    String BIND_PROP = "bind";
    String SMTPS_BIND_PROP = "smtps-bind";
    String LOCAL_DOMAINS_PROP = "local-domains";

    /**
     * One or more {@code host:port} pairs for the plain text (+ STARTTLS) listener; empty for none.
     */
    List<String> getBindAddresses();

    /**
     * One or more {@code host:port} pairs for the implicit TLS listener; empty for none.
     */
    List<String> getSmtpsBindAddresses();

    /**
     * The domains whose addresses belong to this server, in lower case: mail for
     * {@code <username>@<local domain>} is delivered to that user.
     */
    Set<String> getLocalDomains();

}
