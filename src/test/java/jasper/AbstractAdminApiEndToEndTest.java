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

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.net.imap.IMAPClient;

/**
 * What the admin API's end-to-end tests share: the password new users are given, the challenge a
 * refused request is answered with, and a way to check from the outside, over a real IMAP
 * connection, whether an account can log in.
 */
public abstract class AbstractAdminApiEndToEndTest extends AbstractEndToEndTest {

    /**
     * New users get a doubled PASSWORD, which satisfies the 8 character minimum.
     */
    protected static final String USER_PASSWORD = PASSWORD + PASSWORD;

    protected static final String CHALLENGE = "Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\"";

    protected static final int SOCKET_TIMEOUT_MS = 10_000;

    protected AbstractAdminApiEndToEndTest() {
        super("jasper-test.conf");
    }

    protected static ObjectNode newUser(
            final String username,
            final String fullName) {
        return MAPPER.createObjectNode()
                .put("username", username)
                .put("fullName", fullName)
                .put("password", USER_PASSWORD);
    }

    protected static ObjectNode general(
            final String fullName,
            final boolean enabled,
            final boolean admin) {
        return MAPPER.createObjectNode().put("fullName", fullName).put("enabled", enabled).put("admin", admin);
    }

    protected final boolean canLogIn(
            final String username,
            final String password) throws Exception {
        final IMAPClient client = new IMAPClient();
        client.setDefaultTimeout(SOCKET_TIMEOUT_MS);
        client.connect("127.0.0.1", imapPort_);
        try {
            return client.login(username, password);
        } finally {
            client.disconnect();
        }
    }

}
