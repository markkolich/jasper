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

package jasper.controllers.api.v1;

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.annotations.parameters.Path;
import jasper.components.profile.UserProfiles;
import jasper.controllers.AbstractController;
import jasper.entities.api.response.MobileConfigEntity;
import jasper.util.PathSegments;

import static curacao.annotations.Route.Method.GET;

/**
 * A user's mail settings as an Apple configuration profile ({@link UserProfiles}).
 *
 * <pre>
 * curl -o mark.mobileconfig http://localhost:8080/jasper/api/v1/users/mark/mobileconfig
 * </pre>
 *
 * <p>The profile holds no password and nothing secret, so like the rest of this API it needs no
 * login. Remote Manager links to the same profile under the admin API ({@link AdminProfiles}).
 */
@Controller
public final class Profiles extends AbstractController {

    private final UserProfiles userProfiles_;

    @Injectable
    public Profiles(
            final UserProfiles userProfiles) {
        userProfiles_ = userProfiles;
    }

    /**
     * The user's iOS/macOS profile. AirDrop it to the device (or open it there) and install it
     * in Settings.
     */
    @Route(value = "^/api/v1/users/" + USERNAME_PATH + "/mobileconfig$",
            methods = GET)
    public MobileConfigEntity getMobileConfigForUser(
            @Path("username") final String encodedUsername) {
        return userProfiles_.getMobileConfig(PathSegments.decode(encodedUsername));
    }

}
