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

package jasper.components.admin;

import com.google.common.collect.Maps;
import com.google.common.hash.HashCode;
import com.google.common.hash.HashFunction;
import com.google.common.hash.Hashing;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import jasper.util.Usernames;
import org.apache.commons.lang3.StringUtils;
import org.apache.james.core.Username;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Says which administrator an admin API request is from, by the username and password in its
 * {@code Authorization} header (HTTP Basic). Only enabled users with {@code admin = true} pass.
 * Nothing is kept between requests that could outlive the account: every request is checked
 * against the user as they are now, so demoting or disabling an admin, or changing their
 * password, locks them out at once.
 *
 * <p>A browser sends the header with every request, and checking a bcrypt hash is slow on
 * purpose (a fifth of a second on a fast machine). So the first check of a username and password
 * is remembered, as a keyed digest of the two beside the password hash it matched, and later
 * requests carrying the same two are compared with that instead, for as long as the user's
 * password hash stays the one it matched.
 */
@Component
public final class AdminAuthenticator {

    private static final Logger LOG = LoggerFactory.getLogger(AdminAuthenticator.class);

    private static final String BASIC_SCHEME = "Basic ";

    private static final int DIGEST_KEY_BYTES = 32;

    /**
     * Characters that would start a new line in the log, or otherwise aren't text.
     */
    private static final Pattern NOT_FOR_THE_LOG = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");
    private static final int LOGGED_NAME_LENGTH = 64;

    private final UserRepository userRepository_;

    /**
     * Keyed with random bytes that never leave this process, so a digest says nothing about the
     * password it was made from.
     */
    private final HashFunction digest_;

    private final Map<Username, Verified> verified_;

    /**
     * A username and password that were checked against {@code passwordHash} and matched.
     */
    private record Verified(
            HashCode digest,
            String passwordHash) {

        Verified {
            checkNotNull(digest, "digest cannot be null.");
            checkNotNull(passwordHash, "passwordHash cannot be null.");
        }

    }

    @Injectable
    public AdminAuthenticator(
            final UserRepository userRepository) {
        verified_ = Maps.newConcurrentMap();

        userRepository_ = userRepository;

        final byte[] key = new byte[DIGEST_KEY_BYTES];
        new SecureRandom().nextBytes(key);
        digest_ = Hashing.hmacSha256(key);
    }

    /**
     * The administrator an {@code Authorization} header's value names, or empty when there is no
     * header, it isn't HTTP Basic, or its username and password aren't an enabled admin's.
     */
    public Optional<User> authenticate(
            @Nullable final String authorization) {
        final String credentials = decode(authorization);
        if (credentials == null) {
            return Optional.empty();
        }

        // "username:password"; the password may have colons of its own, the username can't.
        final String name = StringUtils.substringBefore(credentials, ":");
        final String password = StringUtils.substringAfter(credentials, ":");
        final Optional<Username> username = Usernames.parse(name);
        if (username.isEmpty()) {
            LOG.warn("Failed admin login for: {}", forLog(name));
            return Optional.empty();
        }

        // Of the username as JAMES spells it, so "ALICE" and "alice" are remembered as one login.
        final HashCode digest = digest_.hashString(username.get().asString() + ":" + password,
                StandardCharsets.UTF_8);
        final Optional<User> admin = getAdmin(username.get());

        final Verified verified = verified_.get(username.get());
        if (verified != null && verified.digest().equals(digest)) {
            if (admin.isPresent() && admin.get().passwordHash().equals(verified.passwordHash())) {
                return admin;
            }

            verified_.remove(username.get(), verified);
        }

        // Checked even for a name that is no admin's, so the time taken doesn't say which names are.
        final boolean authentic = userRepository_.isAuthentic(username.get(), password).isPresent();
        if (!authentic || admin.isEmpty()) {
            LOG.warn("Failed admin login for: {}", forLog(name));
            return Optional.empty();
        }

        // Beside the hash read before the check: had the password changed in between, the next
        // request finds a different hash on the user and is checked in full again.
        verified_.put(username.get(), new Verified(digest, admin.get().passwordHash()));
        LOG.info("Admin login: {}", admin.get().username());

        return admin;
    }

    /**
     * The "username:password" inside a Basic {@code Authorization} header's value, or null.
     */
    @Nullable
    private static String decode(
            @Nullable final String authorization) {
        // The scheme's name is not case sensitive.
        if (authorization == null || !authorization.regionMatches(true, 0, BASIC_SCHEME, 0, BASIC_SCHEME.length())) {
            return null;
        }

        try {
            final String encoded = authorization.substring(BASIC_SCHEME.length());
            final byte[] decoded = Base64.getDecoder().decode(encoded.trim());
            final String credentials = new String(decoded, StandardCharsets.UTF_8);
            return credentials.contains(":") ? credentials : null;
        } catch (final IllegalArgumentException e) {
            // Not Base64.
            return null;
        }
    }

    /**
     * A name as it may be written to the log. Whoever sends a request chooses the name, without
     * having to log in, so it is cut short and can't start a line of its own.
     */
    private static String forLog(
            final String name) {
        return NOT_FOR_THE_LOG.matcher(StringUtils.left(name, LOGGED_NAME_LENGTH)).replaceAll("?");
    }

    /**
     * The user, if they are an enabled administrator.
     */
    private Optional<User> getAdmin(
            final Username username) {
        return userRepository_.getUser(username)
                .filter(User::enabled)
                .filter(User::admin);
    }

}
