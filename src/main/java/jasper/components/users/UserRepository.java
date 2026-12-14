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

package jasper.components.users;

import jasper.entities.users.User;
import org.apache.james.core.Username;
import org.apache.james.mailbox.Authenticator;
import org.apache.james.mailbox.Authorizator;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The set of user accounts. Doubles as the JAMES {@link Authenticator} (checks LOGIN /
 * AUTHENTICATE credentials) and {@link Authorizator} (decides whether one user may act as
 * another, e.g. via SASL PLAIN's authorization identity).
 *
 * <p>This is storage only; {@link UserAccountManager} layers the side effects (mailboxes,
 * quotas, disconnecting sessions) on top.
 */
public interface UserRepository extends Authenticator, Authorizator {

    /**
     * All users, sorted by username.
     */
    List<User> getUsers();

    Optional<User> getUser(
            final Username username);

    /**
     * Adds a new user; fails if one with the same username already exists.
     */
    void create(
            final User user);

    /**
     * Replaces an existing user, matched by username.
     */
    void update(
            final User user);

    void delete(
            final Username username);

    /**
     * Narrows {@link Authenticator#isAuthentic} to throw nothing: users are in memory.
     */
    @Override
    Optional<Username> isAuthentic(
            final Username username,
            final CharSequence password);

    /**
     * When the user last logged in successfully, since the server started.
     */
    Optional<Instant> getLastLogin(
            final Username username);

}
