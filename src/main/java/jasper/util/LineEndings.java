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

/**
 * A message's lines end in CRLF (RFC 5322), and IMAP hands a message to clients exactly as it was
 * stored, so a message saved with Unix line endings reaches them with bare LFs; iOS Mail stops
 * syncing at one. Converts every bare LF, and every bare CR, to CRLF.
 */
public final class LineEndings {

    private static final byte CR = '\r';
    private static final byte LF = '\n';

    private LineEndings() {
    }

    /**
     * The message with CRLF line endings: {@code message} itself when every line already ends
     * in CRLF, a converted copy otherwise.
     */
    public static byte[] toCrlf(
            final byte[] message) {
        final int bare = countBareLineEndings(message);
        if (bare == 0) {
            return message;
        }

        final byte[] converted = new byte[message.length + bare];
        int read = 0;
        int written = 0;
        while (read < message.length) {
            final byte b = message[read++];
            if (b == CR || b == LF) {
                converted[written++] = CR;
                converted[written++] = LF;
                if (b == CR && read < message.length && message[read] == LF) {
                    read++;
                }
            } else {
                converted[written++] = b;
            }
        }

        return converted;
    }

    /**
     * How many LFs aren't preceded by a CR, plus how many CRs aren't followed by an LF.
     */
    private static int countBareLineEndings(
            final byte[] message) {
        int bare = 0;
        int read = 0;
        while (read < message.length) {
            final byte b = message[read++];
            if (b == CR && read < message.length && message[read] == LF) {
                read++;
            } else if (b == CR || b == LF) {
                bare++;
            }
        }

        return bare;
    }

}
