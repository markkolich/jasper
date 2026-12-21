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

package jasper.entities.api.response.v1;

import jasper.entities.api.response.ApiResponse;

import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

public record StatusResponse(
        String version,
        String buildNumber,
        Imap imap,
        Smtp smtp,
        int users) implements ApiResponse {

    public StatusResponse {
        checkNotNull(version, "version cannot be null.");
        checkNotNull(buildNumber, "buildNumber cannot be null.");
        checkNotNull(imap, "imap cannot be null.");
        checkNotNull(smtp, "smtp cannot be null.");
    }

    public record Imap(
            List<String> listenAddresses,
            List<String> imapsListenAddresses,
            boolean startTls,
            boolean requireSsl,
            long connections) {

        public Imap {
            checkNotNull(listenAddresses, "listenAddresses cannot be null.");
            checkNotNull(imapsListenAddresses, "imapsListenAddresses cannot be null.");
        }

    }

    public record Smtp(
            List<String> listenAddresses,
            List<String> smtpsListenAddresses,
            boolean startTls) {

        public Smtp {
            checkNotNull(listenAddresses, "listenAddresses cannot be null.");
            checkNotNull(smtpsListenAddresses, "smtpsListenAddresses cannot be null.");
        }

    }

}
