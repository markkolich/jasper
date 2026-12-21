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

import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import org.apache.james.core.Username;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class AdminAuthenticatorTest {

    private static final Username ALICE = Username.of("alice");
    private static final String PASSWORD = "secret";

    private final UserRepository users_;

    private final AdminAuthenticator authenticator_;

    public AdminAuthenticatorTest() {
        users_ = Mockito.mock(UserRepository.class);
        authenticator_ = new AdminAuthenticator(users_);
    }

    /**
     * A browser sends the same username and password with every request; only the first is
     * worth a bcrypt check.
     */
    @Test
    public void sameLoginIsCheckedInFullOnceTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));

        for (int i = 0; i < 3; i++) {
            assertEquals("alice", authenticator_.authenticate(basic("alice:secret")).orElseThrow().username());
        }

        Mockito.verify(users_, Mockito.times(1)).isAuthentic(ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    /**
     * A username is one account however its capitals are typed, and one remembered login.
     */
    @Test
    public void sameLoginInOtherCapitalsIsNotCheckedAgainTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));

        assertTrue(authenticator_.authenticate(basic("alice:secret")).isPresent());
        assertTrue(authenticator_.authenticate(basic("ALICE:secret")).isPresent());
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isPresent());
        Mockito.verify(users_, Mockito.times(1)).isAuthentic(ArgumentMatchers.any(), ArgumentMatchers.any());

        // Capitals in the password are another password.
        assertTrue(authenticator_.authenticate(basic("alice:SECRET")).isEmpty());
    }

    @Test
    public void wrongPasswordIsNeverRememberedTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));
        Mockito.when(users_.isAuthentic(ALICE, "nope")).thenReturn(Optional.empty());

        assertTrue(authenticator_.authenticate(basic("alice:secret")).isPresent());
        assertTrue(authenticator_.authenticate(basic("alice:nope")).isEmpty());
        assertTrue(authenticator_.authenticate(basic("alice:nope")).isEmpty());
        Mockito.verify(users_, Mockito.times(2)).isAuthentic(ALICE, "nope");
    }

    /**
     * What was remembered about a login holds only while the account's password is the one it
     * was checked against.
     */
    @Test
    public void changedPasswordIsCheckedAgainTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isPresent());

        givenAlice("another hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.empty());
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isEmpty());
        Mockito.verify(users_, Mockito.times(2)).isAuthentic(ALICE, PASSWORD);
    }

    @Test
    public void rememberedLoginIsNoUseOnceDemotedOrDisabledTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isPresent());

        givenAlice("hash", true, false);
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isEmpty());

        givenAlice("hash", false, true);
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isEmpty());

        Mockito.when(users_.getUser(ALICE)).thenReturn(Optional.empty());
        assertTrue(authenticator_.authenticate(basic("alice:secret")).isEmpty());
    }

    @Test
    public void usersWhoAreNotAdminsAreRefusedWithTheRightPasswordTooTest() {
        givenAlice("hash", true, false);
        Mockito.when(users_.isAuthentic(ALICE, PASSWORD)).thenReturn(Optional.of(ALICE));

        assertTrue(authenticator_.authenticate(basic("alice:secret")).isEmpty());
    }

    @Test
    public void readsTheHeaderAsBrowsersSendItTest() {
        givenAlice("hash", true, true);
        Mockito.when(users_.isAuthentic(ALICE, "a:b:c")).thenReturn(Optional.of(ALICE));

        // The scheme in any case, a username in any case, and a password with colons of its own.
        final String header = basic("ALICE:a:b:c").replace("Basic", "basic");
        assertTrue(authenticator_.authenticate(header).isPresent());
        Mockito.verify(users_).isAuthentic(ALICE, "a:b:c");
    }

    @Test
    public void anythingElseIsNobodyTest() {
        for (final String authorization : Arrays.asList(null, "", "Basic", "Basic ", "Basic !!!", "Bearer abc",
                basic("no colon"), basic("a@b@c:secret"), basic(":secret"))) {
            assertTrue(authenticator_.authenticate(authorization).isEmpty(), authorization);
        }

        Mockito.verify(users_, Mockito.never()).isAuthentic(ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    private void givenAlice(
            final String passwordHash,
            final boolean enabled,
            final boolean admin) {
        Mockito.when(users_.getUser(ALICE)).thenReturn(Optional.of(new User(ALICE.asString(), passwordHash, null,
                enabled, admin, null, null, Instant.EPOCH)));
    }

    private static String basic(
            final String credentials) {
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

}
