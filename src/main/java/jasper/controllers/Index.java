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

package jasper.controllers;

import curacao.annotations.Controller;
import curacao.annotations.Injectable;
import curacao.annotations.Route;
import curacao.core.servlet.HttpRequest;
import curacao.core.servlet.HttpResponse;
import curacao.entities.mediatype.document.TextPlainUtf8CuracaoEntity;
import jasper.components.admin.AdminAuthenticator;
import jasper.components.freemarker.JasperFreeMarkerContent;
import jasper.components.vite.ViteManifest;
import jasper.entities.users.User;
import jasper.filters.AllowedHostFilter;

import static curacao.annotations.Route.Method.GET;
import static curacao.core.servlet.HttpStatus.SC_UNAUTHORIZED;

/**
 * The one HTML page: FreeMarker renders the shell (build version, context path, server name, and
 * the Vite assets to load), then the Vue front end in {@code src/main/webapp} takes over and
 * draws Remote Manager from the JSON API ({@code /api/v1/admin}). Every path outside the API and
 * the static files gets this page, so the Vue router's history-mode URLs
 * ({@code /jasper/users/mark}, say) work on reload.
 *
 * <p>The page is for administrators only, like the admin API behind it: asking for it is what
 * makes a browser prompt for a username and password, before anything of Remote Manager is
 * shown. The static files the page loads (the app's scripts and styles) are served to anyone;
 * they hold no data.
 */
@Controller
public final class Index {

    private static final String TEMPLATE_ATTR_VITE = "vite";

    private final AdminAuthenticator adminAuthenticator_;
    private final ViteManifest viteManifest_;

    @Injectable
    public Index(
            final AdminAuthenticator adminAuthenticator,
            final ViteManifest viteManifest) {
        adminAuthenticator_ = adminAuthenticator;
        viteManifest_ = viteManifest;
    }

    @Route(value = "^(?!/api/|/static/).*$",
            methods = GET,
            filters = AllowedHostFilter.class)
    public Object index(
            final HttpRequest request,
            final HttpResponse response) throws Exception {
        // The page, or a line of text in its place: Curacao renders either by what it is.
        return new AbstractBasicAuthClosure<>(adminAuthenticator_, request, response) {
            @Override
            public Object authorized(
                    final User admin) {
                return JasperFreeMarkerContent.newHtmlBuilder("templates/index.ftl")
                        .withAttr(TEMPLATE_ATTR_VITE, viteManifest_.getAssets())
                        .build();
            }

            @Override
            public Object unauthorized() {
                return new TextPlainUtf8CuracaoEntity(SC_UNAUTHORIZED, "Remote Manager is for administrators. "
                        + "Reload the page to log in with the username and password of an account that has "
                        + "administrator rights.");
            }
        }.execute();
    }

}
