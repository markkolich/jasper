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

package jasper.components.imap;

import com.google.common.collect.ImmutableMap;
import org.apache.james.imap.api.ImapConfiguration;
import org.apache.james.imap.api.ImapMessage;
import org.apache.james.imap.api.process.ImapProcessor;
import org.apache.james.imap.api.process.ImapSession;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * JAMES's default processor chain, with the processor for some request types replaced.
 *
 * <p>JAMES assembles its chain internally ({@code DefaultProcessor.createDefaultProcessor})
 * with no hook to swap one processor out. Rather than copy that ~40 processor assembly, this
 * wraps the stock chain and routes chosen request classes (matched exactly, so subclasses
 * such as XLIST's request still go to JAMES) to our own processors first.
 */
public final class OverridingImapProcessor implements ImapProcessor {

    private final ImapProcessor delegate_;
    private final Map<Class<? extends ImapMessage>, ImapProcessor> overrides_;

    public OverridingImapProcessor(
            final ImapProcessor delegate,
            final Map<Class<? extends ImapMessage>, ImapProcessor> overrides) {
        delegate_ = delegate;
        overrides_ = ImmutableMap.copyOf(overrides);
    }

    @Override
    public Mono<Void> processReactive(
            final ImapMessage message,
            final Responder responder,
            final ImapSession session) {
        return overrides_.getOrDefault(message.getClass(), delegate_)
                .processReactive(message, responder, session);
    }

    @Override
    public void process(
            final ImapMessage message,
            final Responder responder,
            final ImapSession session) {
        overrides_.getOrDefault(message.getClass(), delegate_)
                .process(message, responder, session);
    }

    @Override
    public void configure(
            final ImapConfiguration imapConfiguration) {
        delegate_.configure(imapConfiguration);
        overrides_.values().forEach(processor -> processor.configure(imapConfiguration));
    }

}
