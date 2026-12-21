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

package jasper.components.users;

import com.google.common.collect.ImmutableList;
import com.kolich.security.hash.PasswordHasher;
import com.typesafe.config.Config;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.config.JasperConfig;
import jasper.entities.users.User;
import jasper.exceptions.JasperException;
import org.apache.james.core.Username;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Users held in memory, loaded at startup from the {@code jasper.users} config list:
 *
 * <pre>
 * users = [
 *   { username = "mark", password = "$2a$12$...", full-name = "Mark", admin = true }
 * ]
 * </pre>
 *
 * Changes made in the admin UI last until the server restarts, the same lifecycle as the
 * in-memory mailboxes. Generate a password hash with {@code tools/HashPassword.java}.
 */
@Component
public final class InMemoryUserRepository implements UserRepository {

    private static final Logger LOG = LoggerFactory.getLogger(InMemoryUserRepository.class);

    private static final String USERS_PROP = "users";
    private static final String USERNAME_PROP = "username";
    private static final String PASSWORD_PROP = "password";
    private static final String FULL_NAME_PROP = "full-name";
    private static final String ADMIN_PROP = "admin";
    private static final String ENABLED_PROP = "enabled";

    private final PasswordHasher pwHasher_;

    /**
     * Checked against when a username doesn't exist, so a failed login takes as long for an
     * unknown user as for a wrong password and doesn't reveal which usernames exist.
     */
    private final String dummyPasswordHash_;

    private final Map<Username, User> users_;
    private final Map<Username, Instant> lastLogins_;

    @Injectable
    public InMemoryUserRepository(
            final JasperConfig jasperConfig) {
        users_ = new ConcurrentHashMap<>();
        lastLogins_ = new ConcurrentHashMap<>();

        pwHasher_ = new PasswordHasher.Builder()
                .build();
        dummyPasswordHash_ = pwHasher_.hash(Long.toHexString(System.nanoTime()));

        final Instant now = Instant.now();
        for (final Config userConfig : jasperConfig.getJasperConfig().getConfigList(USERS_PROP)) {
            create(new User(
                    userConfig.getString(USERNAME_PROP),
                    userConfig.getString(PASSWORD_PROP),
                    userConfig.hasPath(FULL_NAME_PROP) ? userConfig.getString(FULL_NAME_PROP) : null,
                    !userConfig.hasPath(ENABLED_PROP) || userConfig.getBoolean(ENABLED_PROP),
                    userConfig.hasPath(ADMIN_PROP) && userConfig.getBoolean(ADMIN_PROP),
                    null,
                    null,
                    now));
        }

        if (users_.isEmpty()) {
            LOG.warn("No users configured under 'jasper.users'; nobody will be able to log in.");
        } else if (users_.values().stream().noneMatch(user -> user.admin() && user.enabled())) {
            LOG.warn("No admin users; nobody can log in to the admin UI. Set 'admin = true' on a user "
                    + "in 'jasper.users'.");
        }
    }

    @Override
    public List<User> getUsers() {
        return users_.values().stream()
                .sorted(Comparator.comparing(User::username))
                .collect(ImmutableList.toImmutableList());
    }

    @Override
    public Optional<User> getUser(
            final Username username) {
        return Optional.ofNullable(users_.get(username));
    }

    @Override
    public void create(
            final User user) {
        if (users_.putIfAbsent(user.toUsername(), user) != null) {
            throw new JasperException("User already exists: " + user.username());
        }
    }

    @Override
    public void update(
            final User user) {
        if (users_.replace(user.toUsername(), user) == null) {
            throw new JasperException("No such user: " + user.username());
        }
    }

    @Override
    public void delete(
            final Username username) {
        users_.remove(username);
        lastLogins_.remove(username);
    }

    @Override
    public Optional<Instant> getLastLogin(
            final Username username) {
        return Optional.ofNullable(lastLogins_.get(username));
    }

    @Override
    public Optional<Username> isAuthentic(
            final Username username,
            final CharSequence password) {
        final User user = users_.get(username);
        final String hash = (user != null) ? user.passwordHash() : dummyPasswordHash_;
        final boolean matches = pwHasher_.verify(password.toString(), hash);

        if (user == null) {
            LOG.debug("Found no user for username: {}", username);
            return Optional.empty();
        } else if (!matches) {
            LOG.debug("Failed authentication attempt for user: {}", username);
            return Optional.empty();
        } else if (!user.enabled()) {
            LOG.debug("Refused login for disabled user: {}", username);
            return Optional.empty();
        }

        lastLogins_.put(username, Instant.now());
        return Optional.of(username);
    }

    @Override
    public AuthorizationState canLoginAsOtherUser(
            final Username username,
            final Username otherUsername) {
        if (!users_.containsKey(otherUsername)) {
            return AuthorizationState.UNKNOWN_USER;
        }

        // No delegation (yet): a user may only ever act as themselves.
        return username.equals(otherUsername) ? AuthorizationState.ALLOWED : AuthorizationState.FORBIDDEN;
    }

}
