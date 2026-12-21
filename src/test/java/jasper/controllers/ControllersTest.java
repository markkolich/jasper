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

package jasper.controllers;

import com.google.common.collect.ImmutableList;
import com.google.common.reflect.ClassPath;
import curacao.annotations.Controller;
import curacao.annotations.Route;
import jasper.annotations.Admin;
import jasper.filters.AdminApiAuthenticationFilter;
import jasper.filters.AllowedHostFilter;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every route answers only an allowed host, and every route for administrators then only an
 * administrator: the filters {@link AbstractController} and {@link AbstractAdminController} give
 * the controllers that extend them. Nothing else checks either, so a controller that extended
 * neither would answer anyone. Finds the controllers by reflection, including any added since this
 * test was written. That the filters run is for {@code JasperEndToEndTest} (a foreign host) and
 * {@code AdminApiLoginEndToEndTest} (no login) to show.
 */
public final class ControllersTest {

    @Test
    public void theBaseControllerChecksTheHostTest() {
        assertEquals(ImmutableList.of(AllowedHostFilter.class), filters(AbstractController.class));
    }

    /**
     * After the host, which it gets from {@link AbstractController}: a foreign host gets its 403
     * before any prompt.
     */
    @Test
    public void theAdminBaseControllerChecksTheLoginTest() {
        assertEquals(AbstractController.class, AbstractAdminController.class.getSuperclass());
        assertEquals(ImmutableList.of(AdminApiAuthenticationFilter.class), filters(AbstractAdminController.class));
    }

    @Test
    public void everyControllerExtendsTheBaseControllerTest() throws Exception {
        final List<Class<?>> controllers = controllers();
        for (final Class<?> controller : controllers) {
            assertTrue(AbstractController.class.isAssignableFrom(controller), controller.getName());
        }

        // The page and the nine API controllers: proof that the search found them.
        assertEquals(10, controllers.size());
    }

    /**
     * The page, every route under {@code /admin/}, and every route that takes the administrator
     * are behind the login; the open API isn't.
     */
    @Test
    public void everyAdministratorsRouteIsInAnAdminControllerTest() throws Exception {
        int routes = 0;
        for (final Class<?> controller : controllers()) {
            final boolean admin = AbstractAdminController.class.isAssignableFrom(controller);
            for (final Method method : controller.getDeclaredMethods()) {
                final Route route = method.getAnnotation(Route.class);
                if (route == null) {
                    continue;
                }

                final boolean forAdministrators = route.value().contains("/admin/")
                        || Index.class.equals(controller) || takesTheAdmin(method);
                assertEquals(forAdministrators, admin, method.toString());
                if (admin) {
                    routes++;
                }
            }
        }

        // The page, Dashboard's five, the profile, Accounts' six and Utilities' one.
        assertEquals(14, routes);
    }

    private static List<Class<?>> filters(
            final Class<?> type) {
        final Controller controller = type.getAnnotation(Controller.class);
        return ImmutableList.copyOf(controller.filters());
    }

    /**
     * The concrete classes under {@code jasper.controllers} with a route.
     */
    private static List<Class<?>> controllers() throws Exception {
        final ImmutableList.Builder<Class<?>> controllers = ImmutableList.builder();
        final ClassPath classPath = ClassPath.from(ControllersTest.class.getClassLoader());
        for (final ClassPath.ClassInfo info : classPath.getTopLevelClassesRecursive("jasper.controllers")) {
            final Class<?> type = info.load();
            if (!Modifier.isAbstract(type.getModifiers()) && hasRoute(type)) {
                controllers.add(type);
            }
        }

        return controllers.build();
    }

    private static boolean hasRoute(
            final Class<?> type) {
        for (final Method method : type.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Route.class)) {
                return true;
            }
        }

        return false;
    }

    private static boolean takesTheAdmin(
            final Method method) {
        for (final Parameter parameter : method.getParameters()) {
            if (parameter.isAnnotationPresent(Admin.class)) {
                return true;
            }
        }

        return false;
    }

}
