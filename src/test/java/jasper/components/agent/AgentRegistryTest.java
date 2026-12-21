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

package jasper.components.agent;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import jasper.components.delivery.MailDelivery;
import jasper.components.delivery.MessageComposer;
import jasper.components.imap.ImapConfig;
import jasper.components.smtp.LocalAddresses;
import jasper.components.smtp.SmtpConfig;
import jasper.components.users.UserRepository;
import jasper.entities.users.User;
import jasper.exceptions.JasperException;
import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class AgentRegistryTest {

    @Test
    public void agentNamesAreReservedAloneAndAtLocalDomainsTest() {
        final AgentRegistry agents = newRegistry();

        assertEquals(List.of("jasper"), agents.getAgents().stream()
                .map(Agent::getName)
                .collect(ImmutableList.toImmutableList()));
        for (final String reserved : List.of("jasper", "JASPER", "jasper@localhost", "jasper@mail.example.com")) {
            assertTrue(agents.isReserved(Username.of(reserved)), reserved);
        }

        for (final String free : List.of("jasper@example.org", "jasper2", "mark", "mark@localhost")) {
            assertFalse(agents.isReserved(Username.of(free)), free);
        }
    }

    /**
     * A configured user with an agent's address stops the server from starting, and says why.
     */
    @Test
    public void configuredUserCannotHaveAnAgentsAddressTest() {
        for (final String username : List.of("Jasper", "jasper@mail.example.com")) {
            final JasperException e = assertThrows(JasperException.class, () -> newRegistry(username));
            assertTrue(e.getMessage().contains("'" + username.toLowerCase(Locale.ROOT) + "' in 'jasper.users'"),
                    e.getMessage());
        }
    }

    /**
     * An agent the hook could never find by its address, or whose name wouldn't be reserved,
     * stops the server from starting.
     */
    @Test
    public void agentNamesMustBeAddressableTest() {
        for (final String name : List.of("Digest", "two words", "a@b", "")) {
            assertThrows(JasperException.class, () -> new AgentRegistry(Mockito.mock(UserRepository.class),
                    new LocalAddresses(Mockito.mock(UserRepository.class), ImmutableSet.of("localhost")),
                    List.of(new NamedAgent(name))), name);
        }

        assertThrows(IllegalArgumentException.class, () -> new AgentRegistry(Mockito.mock(UserRepository.class),
                new LocalAddresses(Mockito.mock(UserRepository.class), ImmutableSet.of("localhost")),
                List.of(new NamedAgent("digest"), new NamedAgent("digest"))));
    }

    private static AgentRegistry newRegistry(
            final String... usernames) {
        final UserRepository users = Mockito.mock(UserRepository.class);
        Mockito.when(users.getUsers()).thenReturn(List.of(usernames).stream()
                .map(username -> new User(username, "hash", null, true, false, null, null, Instant.EPOCH))
                .collect(ImmutableList.toImmutableList()));
        final SmtpConfig smtpConfig = Mockito.mock(SmtpConfig.class);
        Mockito.when(smtpConfig.getLocalDomains()).thenReturn(ImmutableSet.of("localhost", "mail.example.com"));

        return new AgentRegistry(users, smtpConfig, Mockito.mock(ImapConfig.class), Mockito.mock(MessageComposer.class),
                Mockito.mock(MailDelivery.class));
    }

    private record NamedAgent(
            String name) implements Agent {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public void onMessage(
                final Username submitter,
                final MailAddress address,
                final byte[] message) {
            // Never called here.
        }

    }

}
