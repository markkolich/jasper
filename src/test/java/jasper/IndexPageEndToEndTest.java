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

package jasper;

import com.kolich.buildversion.BuildVersion;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one HTML page, which boots Remote Manager's Vue front end, and the static files it loads.
 */
public final class IndexPageEndToEndTest extends AbstractEndToEndTest {

    /**
     * Where {@code vite build} writes its manifest; absent when the front end build was skipped.
     */
    private static final String VITE_MANIFEST = "src/main/webapp/static/app/manifest.json";

    private static final Pattern MODULE_SCRIPT =
            Pattern.compile("<script type=\"module\" src=\"(/jasper/static/app/assets/[^\"]+\\.js)\">");
    private static final Pattern STYLESHEET =
            Pattern.compile("<link rel=\"stylesheet\" href=\"(/jasper/static/app/assets/[^\"]+\\.css)\">");

    public IndexPageEndToEndTest() {
        super("jasper-test.conf");
    }

    /**
     * Every page of the app is the same page, so its URLs work when opened directly or reloaded.
     */
    @Test
    public void everyPathOutsideTheApiGetsTheIndexPageTest() throws Exception {
        for (final String path : List.of("/", "/users", "/users/bob@example.com", "/new-user", "/diagnostics", "/login",
                "/foobar")) {
            final HttpResponse<String> page = getPage(ADMIN, path);
            assertEquals(200, page.statusCode(), path);
            assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("text/html"), path);
            assertTrue(page.body().contains("<title>Jasper Mail</title>"), path);
            assertTrue(page.body().contains("<div id=\"app\" data-context-path=\"/jasper\""), path);
            assertTrue(page.body().contains("data-build-number=\"" + BuildVersion.getInstance().getBuildNumber()
                    + "\""), path);
            assertTrue(page.body().contains("data-server-name=\"localhost\""), path);
        }

        assertFalse(get("/foobar").body().contains("id=\"app\""), "the API isn't the page");
        assertEquals(404, get("/foobar").statusCode());
        assertEquals(404, getPage(null, "/static/foobar.js").statusCode());
    }

    /**
     * The page is an administrator's, like the admin API behind it: asking for it is what makes
     * a browser prompt, and nobody else is shown anything of the app.
     */
    @Test
    public void theIndexPageNeedsAnAdministratorTest() throws Exception {
        for (final String refused : Arrays.asList(null, credentials("bob@example.com", PASSWORD),
                credentials("alice", "nope"))) {
            for (final String path : List.of("/", "/users", "/users/alice", "/foobar")) {
                final HttpResponse<String> page = getPage(refused, path);
                assertEquals(401, page.statusCode(), refused + " " + path);
                assertEquals("Basic realm=\"Jasper Remote Manager\", charset=\"UTF-8\"",
                        page.headers().firstValue("WWW-Authenticate").orElse(null), refused + " " + path);
                assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("application/json"), path);
                assertEquals(401, MAPPER.readTree(page.body()).path("statusCode").asInt(), page.body());
                assertFalse(page.body().contains("id=\"app\""), page.body());
                assertFalse(page.body().contains("/static/app/"), page.body());
            }
        }
    }

    @Test
    public void staticFilesAreServedButNotListedTest() throws Exception {
        final HttpResponse<String> robots = getPage(null, "/static/robots.txt");
        assertEquals(200, robots.statusCode());
        assertTrue(robots.body().contains("Disallow: /"), robots.body());

        assertEquals(403, getPage(null, "/static/").statusCode());
    }

    @Test
    public void theIndexPageLoadsTheBuiltFrontEndTest() throws Exception {
        final String page = getPage(ADMIN, "/").body();
        if (!Files.exists(Paths.get(VITE_MANIFEST))) {
            assertTrue(page.contains("The front end has not been built"), page);
            return;
        }

        final Matcher script = MODULE_SCRIPT.matcher(page);
        assertTrue(script.find(), page);
        final String scriptPath = script.group(1).substring("/jasper".length());
        final HttpResponse<String> bundle = getPage(null, scriptPath);
        assertEquals(200, bundle.statusCode());
        assertTrue(bundle.headers().firstValue("Content-Type").orElse("").contains("javascript"));
        final Matcher stylesheet = STYLESHEET.matcher(page);

        assertTrue(stylesheet.find(), page);
        final String stylesheetPath = stylesheet.group(1).substring("/jasper".length());
        assertEquals(200, getPage(null, stylesheetPath).statusCode());
    }

}
