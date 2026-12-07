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
import io.micronaut.web.router.Router;
import io.micronaut.web.router.resource.StaticResourceResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.Serial;
import java.util.List;

/**
 * Lets Vaadin serve the root of the application next to Micronaut: a request goes to Micronaut when a
 * route or a static resource matches it, or its path is excluded with {@code vaadin.exclude-urls}.
 * Every other request is forwarded to the Vaadin servlet. The root of the application, {@code /}, always
 * goes to Vaadin, even when a static resource such as an {@code index.html} would match it.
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

    VaadinRootFilter(Router router, StaticResourceResolver staticResources, List<String> excludeUrls) {
        this.router = router;
        this.staticResources = staticResources;
        this.excludeUrls = List.copyOf(excludeUrls);
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        String path = contextRelativePath(request);
        // a WebSocket upgrade, such as Vaadin's push, is handled by the container's WebSocket filter
        if (handledByMicronaut(request, path) || WEBSOCKET.equalsIgnoreCase(request.getHeader(UPGRADE))) {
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

    private boolean handledByMicronaut(HttpServletRequest request, String path) {
        for (String pattern : excludeUrls) {
            if (PathMatcher.ANT.matches(pattern, path)) {
                return true;
            }
        }
        // the routes of Micronaut include the context path of the application
        if (router.find(routeMethod(request), request.getContextPath() + path, null).findAny().isPresent()) {
            return true;
        }
        return !ROOT.equals(path) && staticResources.resolve(path).isPresent();
    }

    /**
     * The method of the route that handles the request: for a CORS preflight, the method it asks for, so
     * that the CORS filter of Micronaut answers the preflights of its routes.
     */
    private static HttpMethod routeMethod(HttpServletRequest request) {
        String requestedMethod = request.getHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD);
        if (HttpMethod.OPTIONS.name().equals(request.getMethod()) && requestedMethod != null) {
            return HttpMethod.parse(requestedMethod);
        }
        return HttpMethod.parse(request.getMethod());
    }
}
