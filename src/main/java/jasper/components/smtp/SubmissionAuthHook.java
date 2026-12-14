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

import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import org.apache.james.core.MaybeSender;
import org.apache.james.core.Username;
import org.apache.james.jwt.OidcSASLConfiguration;
import org.apache.james.protocols.api.ProtocolSession;
import org.apache.james.protocols.smtp.SMTPRetCode;
import org.apache.james.protocols.smtp.SMTPSession;
import org.apache.james.protocols.smtp.hook.AuthHook;
import org.apache.james.protocols.smtp.hook.HookResult;
import org.apache.james.protocols.smtp.hook.HookReturnCode;
import org.apache.james.protocols.smtp.hook.MailHook;

import java.util.Optional;

/**
 * Who may submit mail: only someone who has logged in with {@code AUTH} as a Jasper user, the
 * same accounts (and passwords) as IMAP. Like IMAP's {@code require-ssl}, a password is refused
 * until the connection is encrypted when {@code sslRequired} is set.
 *
 * <p>A login doesn't outlive the account it was made with: every message starts by checking that
 * the user still exists, is still enabled, and still has the password they logged in with, and
 * the connection is closed if not. So disabling or deleting a user, or changing their password,
 * ends their open SMTP connections at their next message.
 */
public final class SubmissionAuthHook implements AuthHook, MailHook {

    /**
     * A connection gets this many wrong passwords before it is closed, so guessing costs a new
     * connection (and a place under the connection limits) every few tries.
     */
    private static final int MAX_FAILED_LOGINS = 3;

    /**
     * The password hash the connection's user logged in with.
     */
    private static final ProtocolSession.AttachmentKey<String> LOGGED_IN_WITH =
            ProtocolSession.AttachmentKey.of("JASPER_LOGGED_IN_WITH", String.class);

    private static final ProtocolSession.AttachmentKey<Integer> FAILED_LOGINS =
            ProtocolSession.AttachmentKey.of("JASPER_FAILED_LOGINS", Integer.class);

    private static final HookResult AUTHENTICATED = HookResult.builder()
            .hookReturnCode(HookReturnCode.ok())
            .smtpReturnCode(SMTPRetCode.AUTH_OK)
            .smtpDescription("2.7.0 Authentication successful")
            .build();

    private static final HookResult AUTHENTICATION_FAILED = HookResult.builder()
            .hookReturnCode(HookReturnCode.deny())
            .smtpReturnCode(SMTPRetCode.AUTH_FAILED)
            .smtpDescription("5.7.8 Authentication failed")
            .build();

    private static final HookResult TOO_MANY_FAILED_LOGINS = HookResult.builder()
            .hookReturnCode(HookReturnCode.disconnected(HookReturnCode.Action.DENY))
            .smtpReturnCode(SMTPRetCode.AUTH_FAILED)
            .smtpDescription("5.7.8 Authentication failed; too many attempts")
            .build();

    private static final HookResult ENCRYPTION_REQUIRED = HookResult.builder()
            .hookReturnCode(HookReturnCode.deny())
            .smtpReturnCode(SMTPRetCode.AUTH_REQUIRED)
            .smtpDescription("5.7.0 Must issue a STARTTLS command first")
            .build();

    private static final HookResult AUTHENTICATION_REQUIRED = HookResult.builder()
            .hookReturnCode(HookReturnCode.deny())
            .smtpReturnCode(SMTPRetCode.AUTH_REQUIRED)
            .smtpDescription("5.7.0 Authentication required")
            .build();

    private static final HookResult LOGIN_NO_LONGER_VALID = HookResult.builder()
            .hookReturnCode(HookReturnCode.disconnected(HookReturnCode.Action.DENYSOFT))
            .smtpReturnCode(SMTPRetCode.SERVICE_NOT_AVAILABLE)
            .smtpDescription("4.7.0 Your login is no longer valid; connect and log in again")
            .build();

    private final UserRepository userRepository_;

    private final boolean sslRequired_;

    public SubmissionAuthHook(
            final UserRepository userRepository,
            final boolean sslRequired) {
        userRepository_ = userRepository;
        sslRequired_ = sslRequired;
    }

    @Override
    public HookResult doAuth(
            final SMTPSession session,
            final Username username,
            final String password) {
        // JAMES stops announcing AUTH before TLS, but still processes one that is sent anyway
        // (for AUTH LOGIN, and AUTH PLAIN without an initial response, only after prompting for
        // the password). The password isn't checked, so this is not a failed login.
        if (sslRequired_ && !session.isTLSStarted()) {
            return ENCRYPTION_REQUIRED;
        }

        final Optional<User> user = userRepository_.isAuthentic(username, password)
                .flatMap(userRepository_::getUser);
        if (user.isEmpty()) {
            final int failed = session.getAttachment(FAILED_LOGINS, ProtocolSession.State.Connection).orElse(0) + 1;
            session.setAttachment(FAILED_LOGINS, failed, ProtocolSession.State.Connection);
            return (failed >= MAX_FAILED_LOGINS) ? TOO_MANY_FAILED_LOGINS : AUTHENTICATION_FAILED;
        }

        session.setUsername(username);
        session.setAttachment(LOGGED_IN_WITH, user.get().passwordHash(), ProtocolSession.State.Connection);

        return AUTHENTICATED;
    }

    /**
     * Not reachable: OAuth is only offered when a SASL configuration is present, and there is none.
     */
    @Override
    public HookResult doSasl(
            final SMTPSession session,
            final OidcSASLConfiguration saslConfiguration,
            final String initialResponse) {
        return HookResult.DECLINED;
    }

    /**
     * {@code MAIL FROM}: the start of every message. Refused until the client has logged in,
     * and the connection closed if the login is no longer good.
     */
    @Override
    public HookResult doMail(
            final SMTPSession session,
            final MaybeSender sender) {
        if (session.getUsername() == null) {
            return AUTHENTICATION_REQUIRED;
        }

        final Optional<String> loggedInWith =
                session.getAttachment(LOGGED_IN_WITH, ProtocolSession.State.Connection);
        final boolean stillValid = userRepository_.getUser(session.getUsername())
                .filter(User::enabled)
                .filter(user -> loggedInWith.filter(user.passwordHash()::equals).isPresent())
                .isPresent();

        return stillValid ? HookResult.DECLINED : LOGIN_NO_LONGER_VALID;
    }

}
