/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.vaadin.servlet;

import io.micronaut.core.util.PathMatcher;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.servlet.engine.DefaultMicronautServlet;
import io.micronaut.web.router.Router;
import io.micronaut.web.router.resource.StaticResourceResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRegistration;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Serial;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lets Vaadin serve the root of the application next to Micronaut: a request that the container assigns
 * to the Micronaut servlet goes to Micronaut when a route or a static resource matches it, or its path is
 * excluded with {@code vaadin.exclude-urls}. Every other request of the Micronaut servlet is forwarded to
 * the Vaadin servlet. At the root of the application, {@code /}, Vaadin takes precedence over a static resource,
 * such as an {@code index.html}: a route of Micronaut that matches {@code /}, or an exclusion of it, still wins.
 * A request that the container maps to another servlet, such as one of the application at {@code /reports/*},
 * goes to that servlet.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class VaadinRootFilter extends HttpFilter {

    static final String NAME = "vaadinRootFilter";

    private static final String ROOT = "/";

    @Serial
    private static final long serialVersionUID = 1L;

    private static final String UPGRADE = "Upgrade";
    private static final String WEBSOCKET = "websocket";

    private final transient Router router;
    private final transient StaticResourceResolver staticResources;
    private final List<String> excludeUrls;
    private final AtomicReference<@Nullable Set<String>> micronautServlets = new AtomicReference<>();

    VaadinRootFilter(Router router, StaticResourceResolver staticResources, List<String> excludeUrls) {
        this.router = router;
        this.staticResources = staticResources;
        this.excludeUrls = List.copyOf(excludeUrls);
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        // a WebSocket upgrade, such as Vaadin's push, is handled by the container's WebSocket filter
        if (!assignedToMicronaut(request) || WEBSOCKET.equalsIgnoreCase(request.getHeader(UPGRADE))) {
            chain.doFilter(request, response);
            return;
        }
        String path = contextRelativePath(request);
        if (handledByMicronaut(request, path)) {
            chain.doFilter(request, response);
            return;
        }
        RequestDispatcher vaadin = request.getServletContext().getNamedDispatcher(VaadinServletInitializer.SERVLET_NAME);
        vaadin.forward(request, response);
    }

    /**
     * The decoded path of the request within the application, as the container maps it to a servlet.
     */
    static String contextRelativePath(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        String path = pathInfo == null ? request.getServletPath() : request.getServletPath() + pathInfo;
        return path.isEmpty() ? ROOT : path;
    }

    /**
     * Whether the container assigns the request to the Micronaut servlet, rather than to a servlet mapped
     * explicitly, such as one of the application or the Vaadin servlet itself.
     */
    private boolean assignedToMicronaut(HttpServletRequest request) {
        Set<String> names = micronautServlets.get();
        if (names == null) {
            // every servlet is registered once the container serves requests
            names = Set.copyOf(micronautServletNames(request.getServletContext()));
            micronautServlets.set(names);
        }
        return names.contains(request.getHttpServletMapping().getServletName());
    }

    /**
     * The names of the servlets of the context that are Micronaut servlets.
     */
    static Set<String> micronautServletNames(ServletContext servletContext) {
        Set<String> names = new HashSet<>();
        for (ServletRegistration registration : servletContext.getServletRegistrations().values()) {
            if (isMicronautServlet(registration.getClassName(), servletContext.getClassLoader())) {
                names.add(registration.getName());
            }
        }
        return Set.copyOf(names);
    }

    private static boolean isMicronautServlet(@Nullable String className, @Nullable ClassLoader classLoader) {
        if (className == null) {
            return false;
        }
        if (DefaultMicronautServlet.class.getName().equals(className)) {
            return true;
        }
        try {
            ClassLoader loader = classLoader == null ? VaadinRootFilter.class.getClassLoader() : classLoader;
            return DefaultMicronautServlet.class.isAssignableFrom(Class.forName(className, false, loader));
        } catch (ClassNotFoundException | LinkageError _) {
            return false;
        }
    }

    private boolean handledByMicronaut(HttpServletRequest request, String path) {
        for (String pattern : excludeUrls) {
            if (PathMatcher.ANT.matches(pattern, path)) {
                return true;
            }
        }
        // the routes and the static resource mappings of Micronaut include the context path of the application
        String fullPath = request.getContextPath() + path;
        if (hasRoute(request, routeMethod(request), fullPath)) {
            return true;
        }
        return !ROOT.equals(path) && staticResources.resolve(fullPath).isPresent();
    }

    /**
     * Whether a route matches the request, with the method, to the path, found as the router finds the route of a
     * request: by the name of the method, so that a custom method, such as {@code REPORT}, finds its routes, and
     * with the URI and the headers of the request, which the conditions of a route may test.
     */
    private boolean hasRoute(HttpServletRequest servletRequest, String methodName, String path) {
        // a request that is only matched against the routes, never sent: the URI is for the conditions of a route
        MutableHttpRequest<?> request = HttpRequest.create(HttpMethod.parse(methodName), routingUri(servletRequest), methodName); // NOSONAR
        Enumeration<String> names = servletRequest.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            Enumeration<String> values = servletRequest.getHeaders(name);
            while (values != null && values.hasMoreElements()) {
                request.getHeaders().add(name, values.nextElement());
            }
        }
        return router.find(request, path).findAny().isPresent();
    }

    /**
     * The URI of the request as the client sent it: its path, still encoded and with the context path, and its
     * query. The router matches the decoded path it is given, so this URI is only seen by the conditions of a route.
     */
    private static String routingUri(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null || path.isEmpty()) {
            path = ROOT;
        }
        String query = request.getQueryString();
        if (query != null && isUri(path + "?" + query)) {
            return path + "?" + query;
        }
        return isUri(path) ? path : ROOT;
    }

    private static boolean isUri(String uri) {
        try {
            new URI(uri);
            return true;
        } catch (URISyntaxException _) {
            return false;
        }
    }

    /**
     * The name of the method of the route that handles the request: for a CORS preflight, the method it asks
     * for, so that the CORS filter of Micronaut answers the preflights of its routes.
     */
    private static String routeMethod(HttpServletRequest request) {
        String requestedMethod = request.getHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD);
        if (HttpMethod.OPTIONS.name().equals(request.getMethod()) && requestedMethod != null) {
            return requestedMethod;
        }
        return request.getMethod();
    }
}
