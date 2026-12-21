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

package jasper.components.smtp;

import jasper.components.users.UserRepository;
import org.apache.james.core.Domain;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;

import java.util.Optional;
import java.util.Set;

/**
 * Which mail addresses are Jasper's own: the configured local domains, and the user each local
 * address belongs to.
 *
 * <p>An address belongs to a user when the whole address is a username (a user named
 * {@code bob@example.com}), or when its domain is one of the local domains and the part before
 * the {@code @} is a username ({@code alice@localhost} for a user named {@code alice}).
 */
public final class LocalAddresses {

    private final UserRepository userRepository_;

    private final Set<String> localDomains_;

    public LocalAddresses(
            final UserRepository userRepository,
            final Set<String> localDomains) {
        userRepository_ = userRepository;
        localDomains_ = localDomains;
    }

    public boolean isLocalDomain(
            final Domain domain) {
        return localDomains_.contains(domain.asString());
    }

    /**
     * The user an address belongs to, if any.
     */
    public Optional<Username> toUser(
            final MailAddress address) {
        return toExistingUser(address.asString())
                .or(() -> isLocalDomain(address.getDomain())
                        ? toExistingUser(address.getLocalPart())
                        : Optional.empty());
    }

    private Optional<Username> toExistingUser(
            final String name) {
        final Username username;
        try {
            username = Username.of(name);
        } catch (final IllegalArgumentException e) {
            // Not something a username can be: too long, say.
            return Optional.empty();
        }

        return userRepository_.getUser(username).map(user -> username);
    }

}
