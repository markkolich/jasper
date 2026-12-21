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

package jasper.util;

import org.apache.james.core.Username;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Reads a username that came from outside (a login form, a URL, a message's recipients).
 * JAMES's {@link Username#of} throws for a name it can't accept: two {@code @}s, say, or one
 * that is too long. Nobody has such a name, so here that is simply nobody.
 */
public final class Usernames {

    private Usernames() {
    }

    public static Optional<Username> parse(
            @Nullable final String username) {
        if (username == null) {
            return Optional.empty();
        }

        try {
            return Optional.of(Username.of(username));
        } catch (final IllegalArgumentException e) {
            return Optional.empty();
        }
    }

}
