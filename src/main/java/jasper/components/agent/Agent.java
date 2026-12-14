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

package jasper.components.agent;

import org.apache.james.core.MailAddress;
import org.apache.james.core.Username;

/**
 * A mail agent built into Jasper. Mail sent over SMTP to {@code <name>@<any local domain>} is
 * handed to the agent of that name ({@code LocalDeliveryHook}) instead of being delivered to a
 * mailbox. Agents are not users: they have no password and no mailbox. Every agent is listed in
 * {@link AgentRegistry}, which also reserves its name, at every local domain, so that no user can have
 * it.
 *
 * <p>An agent that answers mail should mark its replies {@code Auto-Submitted: auto-replied}
 * and leave unanswered any message that is itself automatic (RFC 3834), or two auto-responders
 * can answer each other for ever.
 */
public interface Agent {

    /**
     * The part before the {@code @} of the agent's addresses: lower case, and a valid username.
     */
    String getName();

    /**
     * Handles a message sent to the agent at {@code address}, as the client sent it, by the
     * {@code submitter}: the Jasper user the SMTP client logged in as. That is who sent the
     * message; its {@code From} is only what the client wrote, which can be anyone. Called on
     * the SMTP connection's thread, after the message was accepted for every other recipient, and
     * once per message whatever the number of the agent's addresses it was sent to. What it throws
     * is logged, and doesn't change what the client is told.
     *
     * <p>The client is told the message was accepted only once every agent has returned, so an
     * agent must return quickly, handing anything slow to a thread of its own: a client that
     * times out sends the message again, and everyone gets it twice. {@code message} is shared
     * with the other agents; don't change it.
     */
    void onMessage(
            final Username submitter,
            final MailAddress address,
            final byte[] message) throws Exception;

}
