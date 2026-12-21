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

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

public final class LineEndingsTest {

    @Test
    public void bareLineFeedsBecomeCrlfTest() {
        assertEquals("Subject: Hi\r\n\r\nHello.\r\n", convert("Subject: Hi\n\nHello.\n"));
    }

    @Test
    public void bareCarriageReturnsBecomeCrlfTest() {
        assertEquals("Subject: Hi\r\n\r\nHello.\r\n", convert("Subject: Hi\r\rHello.\r"));
    }

    @Test
    public void mixedLineEndingsAllBecomeCrlfTest() {
        assertEquals("a\r\nb\r\nc\r\nd\r\n\r\n", convert("a\r\nb\nc\rd\n\r\n"));
    }

    @Test
    public void messageAlreadyInCrlfIsReturnedAsIsTest() {
        final byte[] message = "Subject: Hi\r\n\r\nHello.\r\n".getBytes(StandardCharsets.US_ASCII);
        assertSame(message, LineEndings.toCrlf(message));
    }

    @Test
    public void messageWithoutLineEndingsIsReturnedAsIsTest() {
        final byte[] empty = new byte[0];
        assertSame(empty, LineEndings.toCrlf(empty));

        final byte[] oneLine = "Subject: Hi".getBytes(StandardCharsets.US_ASCII);
        assertSame(oneLine, LineEndings.toCrlf(oneLine));
    }

    @Test
    public void bytesOtherThanLineEndingsAreKeptTest() {
        final byte[] message = {(byte) 0xC3, (byte) 0xA9, '\n', 0, (byte) 0xFF};
        final byte[] expected = {(byte) 0xC3, (byte) 0xA9, '\r', '\n', 0, (byte) 0xFF};
        assertArrayEquals(expected, LineEndings.toCrlf(message));
    }

    private static String convert(
            final String message) {
        final byte[] converted = LineEndings.toCrlf(message.getBytes(StandardCharsets.US_ASCII));
        return new String(converted, StandardCharsets.US_ASCII);
    }

}
