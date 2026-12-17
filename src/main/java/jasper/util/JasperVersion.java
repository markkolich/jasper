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

package jasper.util;

import com.kolich.buildversion.BuildVersion;

/**
 * This build of Jasper, as mail headers name it, so that a message says which build handled it.
 * {@link #describe()}, "Jasper 0.1, build 0bc0a3b", goes in SMTP's {@code Received:} header and in
 * {@code X-Jasper-Delivered:} on every message Jasper delivers; {@link #mailer()},
 * "Jasper/0bc0a3b (+https://github.com/markkolich/jasper)", in the style of an HTTP
 * {@code User-Agent}, goes in {@code X-Mailer:} on the messages Jasper writes.
 */
public final class JasperVersion {

    private static final String MAILER_FORMAT = "Jasper/%s (+%s)";

    private static final String PROJECT_URL = "https://github.com/markkolich/jasper";

    private JasperVersion() {
    }

    public static String describe() {
        final BuildVersion build = BuildVersion.getInstance();
        return "Jasper " + build.getVersion() + ", build " + build.getBuildNumber();
    }

    public static String mailer() {
        return String.format(MAILER_FORMAT, BuildVersion.getInstance().getBuildNumber(), PROJECT_URL);
    }

}
