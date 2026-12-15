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

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import jasper.components.agent.Agent;
import jasper.components.delivery.MailDelivery;
import jasper.components.users.UserRepository;
import jasper.entities.delivery.DeliveryResult;
import jasper.entities.users.User;
import org.apache.james.core.MailAddress;
import org.apache.james.core.MaybeSender;
import org.apache.james.core.Username;
import org.apache.james.mailbox.exception.MailboxException;
import org.apache.james.protocols.smtp.MailEnvelope;
import org.apache.james.protocols.smtp.SMTPSession;
import org.apache.james.protocols.smtp.hook.HookResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What {@link LocalDeliveryHook} promises the agents registered with it, and the client.
 */
public final class LocalDeliveryHookTest {

    private static final byte[] MESSAGE = "Subject: Hi\r\n\r\nHello.\r\n".getBytes(StandardCharsets.UTF_8);

    private static final String ACCEPTED = "250";
    private static final String MAILBOX_FULL = "552";
    private static final String TRY_AGAIN = "451";

    private final UserRepository users_;
    private final MailDelivery mailDelivery_;

    private final RecordingAgent echo_;
    private final RecordingAgent digest_;

    public LocalDeliveryHookTest() {
        users_ = Mockito.mock(UserRepository.class);
        mailDelivery_ = Mockito.mock(MailDelivery.class);
        echo_ = new RecordingAgent("echo", false);
        digest_ = new RecordingAgent("digest", false);
    }

    /**
     * An agent addressed twice, in two spellings, is called once, with the first address; an
     * agent at a domain that isn't local is nobody.
     */
    @Test
    public void eachAgentIsCalledOnceWithItsFirstAddressTest() throws Exception {
        final HookResult result = hook(echo_, digest_).onMessage(session(),
                mail("ECHO@localhost", "digest@example.org", "echo@mail.example.com", "digest@mail.example.com"));

        assertEquals(ACCEPTED, result.getSmtpRetCode());
        assertEquals(List.of(new MailAddress("ECHO@localhost")), echo_.addresses_);
        assertEquals(List.of(new MailAddress("digest@mail.example.com")), digest_.addresses_);
        assertEquals(List.of(Username.of("mark")), echo_.submitters_);
        assertArrayEquals(MESSAGE, echo_.messages_.get(0));
    }

    /**
     * What an agent throws is logged; the other agents still run, and the client is still told
     * the message was accepted.
     */
    @Test
    public void failingAgentChangesNothingForTheClientTest() throws Exception {
        final RecordingAgent broken = new RecordingAgent("broken", true);

        final HookResult result = hook(broken, echo_).onMessage(session(),
                mail("broken@localhost", "echo@localhost"));

        assertEquals(ACCEPTED, result.getSmtpRetCode());
        assertEquals(1, broken.addresses_.size());
        assertEquals(1, echo_.addresses_.size());
    }

    /**
     * A client told to try again sends the message again, so no agent runs for a message that
     * wasn't accepted.
     */
    @Test
    public void noAgentRunsWhenTheMessageIsRefusedTest() throws Exception {
        Mockito.when(users_.getUser(Username.of("mark"))).thenReturn(Optional.of(user("mark")));

        Mockito.when(mailDelivery_.deliver(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenReturn(ImmutableList.of(DeliveryResult.failed("mark", "INBOX", "Over quota")));
        assertEquals(MAILBOX_FULL, hook(echo_).onMessage(session(), mail("mark@localhost", "echo@localhost"))
                .getSmtpRetCode());

        Mockito.when(mailDelivery_.deliver(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenThrow(new MailboxException("Broken"));
        assertEquals(TRY_AGAIN, hook(echo_).onMessage(session(), mail("mark@localhost", "echo@localhost"))
                .getSmtpRetCode());

        assertTrue(echo_.addresses_.isEmpty());
    }

    private LocalDeliveryHook hook(
            final Agent... agents) {
        return new LocalDeliveryHook(new LocalAddresses(users_, ImmutableSet.of("localhost", "mail.example.com")),
                mailDelivery_, List.of(agents));
    }

    private static SMTPSession session() {
        final SMTPSession session = Mockito.mock(SMTPSession.class);
        Mockito.when(session.getUsername()).thenReturn(Username.of("mark"));

        return session;
    }

    private static MailEnvelope mail(
            final String... recipients) throws Exception {
        final List<MailAddress> addresses = Lists.newArrayList();
        for (final String recipient : recipients) {
            addresses.add(new MailAddress(recipient));
        }

        final MailEnvelope mail = Mockito.mock(MailEnvelope.class);
        Mockito.when(mail.getRecipients()).thenReturn(addresses);
        Mockito.when(mail.getMaybeSender()).thenReturn(MaybeSender.of(new MailAddress("mark@localhost")));
        Mockito.when(mail.getSize()).thenReturn((long) MESSAGE.length);
        Mockito.when(mail.getMessageInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(MESSAGE));

        return mail;
    }

    private static User user(
            final String username) {
        return new User(username, "hash", null, true, false, null, null, Instant.EPOCH);
    }

    private static final class RecordingAgent implements Agent {

        private final String name_;
        private final boolean fails_;

        private final List<Username> submitters_;
        private final List<MailAddress> addresses_;
        private final List<byte[]> messages_;

        private RecordingAgent(
                final String name,
                final boolean fails) {
            submitters_ = Lists.newArrayList();
            addresses_ = Lists.newArrayList();
            messages_ = Lists.newArrayList();

            name_ = name;
            fails_ = fails;
        }

        @Override
        public String getName() {
            return name_;
        }

        @Override
        public void onMessage(
                final Username submitter,
                final MailAddress address,
                final byte[] message) {
            submitters_.add(submitter);
            addresses_.add(address);
            messages_.add(message);
            if (fails_) {
                throw new IllegalStateException("This agent always fails.");
            }
        }

    }

}
