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

package jasper;

import com.google.common.reflect.ClassPath;
import curacao.annotations.Route;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Who may use the admin API ({@code /api/v1/admin}): every route is behind an administrator's
 * username and password, everyone else is refused the way a browser expects, and nothing a
 * refused request asked for takes effect.
 */
public final class AdminApiLoginEndToEndTest extends AbstractAdminApiEndToEndTest {

    @Test
    public void everyAdminRouteNeedsAnAdministratorTest() throws Exception {
        for (final String path : List.of("/admin/server", "/admin/users", "/admin/users/alice", "/admin/config",
                "/admin/users/alice/mobileconfig")) {
            final HttpResponse<String> response = send(null, "GET", path, null);
            assertEquals(401, response.statusCode(), path);
            assertEquals(401, MAPPER.readTree(response.body()).path("statusCode").asInt(), path);
            assertEquals(CHALLENGE, response.headers().firstValue("WWW-Authenticate").orElse(null), path);
        }

        assertEquals(401, send(null, "POST", "/admin/users", newUser("yuri", null)).statusCode());
        assertEquals(401, send(null, "PUT", "/admin/users/bob@example.com",
                general(null, false, false)).statusCode());
        assertEquals(401, send(null, "PUT", "/admin/users/bob@example.com/quota",
                MAPPER.createObjectNode().put("messages", 0)).statusCode());
        assertEquals(401, send(null, "DELETE", "/admin/users/bob@example.com/sessions", null).statusCode());
        assertEquals(401, send(null, "DELETE", "/admin/users/bob@example.com", null).statusCode());

        // Nothing above took effect.
        assertTrue(canLogIn("bob@example.com", PASSWORD));
        assertFalse(canLogIn("yuri", USER_PASSWORD));
    }

    /**
     * The check is made by each route itself, so one written without it would be open to anyone.
     * This asks every route the controllers declare under the admin API, found by reflection,
     * including any added since this test was written.
     */
    @Test
    public void everyRouteUnderAdminIsBehindTheLoginTest() throws Exception {
        final ClassLoader classLoader = getClass().getClassLoader();
        int routes = 0;
        for (final ClassPath.ClassInfo info : ClassPath.from(classLoader)
                .getTopLevelClassesRecursive("jasper.controllers")) {
            for (final Method method : info.load().getDeclaredMethods()) {
                final Route route = method.getAnnotation(Route.class);
                if (route == null || !route.value().contains("/admin/")) {
                    continue;
                }

                routes += assertEveryMethodNeedsALogin(route);
            }
        }

        // Dashboard's four, the profile, Accounts' six and Utilities' one: proof that the search
        // found them.
        assertEquals(13, routes);
    }

    /**
     * Each is answered like no login at all: a 401 that asks again, which is what has a browser
     * prompt for another try.
     */
    @Test
    public void nonAdminsAndWrongPasswordsAreRefusedTest() throws Exception {
        for (final String refused : List.of(credentials("bob@example.com", PASSWORD), credentials("alice", "nope"),
                credentials("nobody", PASSWORD), credentials("", ""), "alice")) {
            final HttpResponse<String> response = send(refused, "GET", "/admin/users", null);
            assertEquals(401, response.statusCode(), refused);
            assertEquals(CHALLENGE, response.headers().firstValue("WWW-Authenticate").orElse(null), refused);
        }

        for (final String authorization : List.of("Basic", "Basic !!!", "Bearer " + ADMIN, ADMIN)) {
            final HttpRequest request = HttpRequest.newBuilder(URI.create(apiBaseUri_ + "/admin/users"))
                    .header("Authorization", authorization)
                    .build();
            final HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(401, response.statusCode(), authorization);
        }
    }

    /**
     * Nothing is kept by the browser but the username and password themselves, and the server
     * hands it nothing to keep: every request stands on its own.
     */
    @Test
    public void administratorIsLetInWithoutACookieTest() throws Exception {
        final HttpResponse<String> users = send(ADMIN, "GET", "/admin/users", null);
        assertEquals(200, users.statusCode(), users.body());
        assertTrue(users.headers().allValues("Set-Cookie").isEmpty());
        assertTrue(users.headers().firstValue("WWW-Authenticate").isEmpty());

        // And again, which is answered from what the first check remembered. That is no help
        // to another password.
        assertEquals(200, send(ADMIN, "GET", "/admin/users", null).statusCode());
        assertEquals(401, send(credentials("alice", PASSWORD + ":more"), "GET", "/admin/users", null).statusCode());
    }

    /**
     * A form on another web site can only post as a form or as plain text, so a POST that isn't
     * declared as JSON is refused, even from a browser that holds an administrator's login.
     */
    @Test
    public void postsMustBeJsonTest() throws Exception {
        final String pat = newUser("pat", null).toString();
        assertEquals(415, send(ADMIN, "POST", "/admin/users", "text/plain", pat).statusCode());
        assertEquals(415, send(ADMIN, "POST", "/admin/users", "application/x-www-form-urlencoded", pat).statusCode());
        assertFalse(canLogIn("pat", USER_PASSWORD));

        assertEquals(400, send(ADMIN, "POST", "/admin/users", JSON, "{\"username\": ").statusCode());
        assertEquals(400, send(ADMIN, "POST", "/admin/users", JSON, "null").statusCode());
    }

    /**
     * A name JAMES won't take as a username (two at signs, say) is nobody: a failed login or a
     * 404, not a server error.
     */
    @Test
    public void impossibleUsernamesAreNobodyTest() throws Exception {
        assertEquals(401, send(credentials("a@b@c", PASSWORD), "GET", "/admin/users", null).statusCode());
        assertEquals(404, send(ADMIN, "GET", "/admin/users/a%40b%40c", null).statusCode());
        assertEquals(404, send(ADMIN, "DELETE", "/admin/users/a%40b%40c", null).statusCode());
        assertEquals(404, send(ADMIN, "GET", "/admin/users/a%40b%40c/mobileconfig", null).statusCode());
        assertEquals(404, get("/users/a@b@c/mailboxes").statusCode());
        assertEquals(404, get("/users/a@b@c/mobileconfig").statusCode());
    }

    /**
     * Asks for the given route without a login, by each of its HTTP methods, and returns how many
     * it asked.
     */
    private int assertEveryMethodNeedsALogin(
            final Route route) throws Exception {
        // "^/api/v1/admin/users/(?<username>[^/]+)/quota$" is "/admin/users/alice/quota".
        final String path = route.value()
                .replaceAll("\\(\\?<\\w+>[^)]+\\)", "alice")
                .replaceAll("^\\^/api/v1|\\$$", "");
        assertTrue(path.matches("[a-z/-]+"), "Not a path this test can ask for: " + route.value());

        for (final Route.Method httpMethod : route.methods()) {
            final boolean hasBody = httpMethod == Route.Method.POST || httpMethod == Route.Method.PUT;
            final HttpResponse<String> response = send(null, httpMethod.name(), path,
                    hasBody ? MAPPER.createObjectNode() : null);
            assertEquals(401, response.statusCode(), httpMethod + " " + path);
            assertEquals(CHALLENGE, response.headers().firstValue("WWW-Authenticate").orElse(null),
                    httpMethod + " " + path);
        }

        return route.methods().length;
    }

}
