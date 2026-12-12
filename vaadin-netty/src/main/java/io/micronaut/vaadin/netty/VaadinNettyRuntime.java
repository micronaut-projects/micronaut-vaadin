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
package io.micronaut.vaadin.netty;

import com.vaadin.flow.server.Constants;
import com.vaadin.flow.server.VaadinServlet;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Context;
import io.micronaut.runtime.event.annotation.EventListener;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.body.AsyncRequestBody;
import io.micronaut.http.body.CloseableByteBody;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import io.micronaut.session.event.SessionDestroyedEvent;
import io.micronaut.session.http.HttpSessionIdResolver;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.vaadin.startup.VaadinStartup;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the Vaadin servlet on Netty: starts Vaadin with the types known at compile time, then serves the
 * requests that {@link VaadinNettyRoutes} hands it, on a thread that may block.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Context
final class VaadinNettyRuntime {

    static final String SERVLET_NAME = "vaadinServlet";
    private static final String PATH_SEPARATOR = "/";
    private static final String VAADIN_PATH = PATH_SEPARATOR + Constants.VAADIN_MAPPING.substring(0, Constants.VAADIN_MAPPING.length() - 1);

    private final NettyServletContext servletContext;
    private final NettyVaadinServlet servlet;
    private final SessionStore<Session> sessionStore;
    private final String prefix;
    private final String contextPath;
    private final ServletConfig servletConfig;
    private final List<HttpSessionIdResolver> sessionIdResolvers;
    private final List<VaadinUserRoles> userRoles;
    private volatile boolean servletInitialized;

    @SuppressWarnings("unchecked")
    VaadinNettyRuntime(ApplicationContext applicationContext,
                       VaadinConfigurationProperties configuration,
                       VaadinStartup startup,
                       @SuppressWarnings("rawtypes") SessionStore sessionStore,
                       HttpServerConfiguration serverConfiguration,
                       List<HttpSessionIdResolver> sessionIdResolvers,
                       List<VaadinUserRoles> userRoles) throws ServletException {
        this.sessionStore = sessionStore;
        this.prefix = prefixOf(configuration.getUrlMapping());
        this.contextPath = contextPathOf(serverConfiguration.getContextPath());
        this.sessionIdResolvers = List.copyOf(sessionIdResolvers);
        this.userRoles = List.copyOf(userRoles);

        List<String> mappings = new ArrayList<>();
        mappings.add(configuration.getUrlMapping());
        NettyServletRegistration registration = new NettyServletRegistration(SERVLET_NAME, NettyVaadinServlet.class.getName(), mappings);
        if (prefix.isEmpty()) {
            registration.setInitParameter(VaadinServlet.INTERNAL_VAADIN_SERVLET_VITE_DEV_MODE_FRONTEND_PATH, "");
        }
        this.servletContext = new NettyServletContext(VaadinNettyRuntime.class.getClassLoader(), registration);
        servletContext.setContextPath(contextPath);
        startup.initialize(servletContext);
        this.servlet = new NettyVaadinServlet(applicationContext);
        this.servletConfig = registration.toServletConfig(servletContext);
        // as a servlet container does with the load-on-startup of the servlet: otherwise on the first request
        if (configuration.isLoadOnStartup()) {
            initServlet();
        }
    }

    /**
     * @return The servlet context of Vaadin
     */
    NettyServletContext servletContext() {
        return servletContext;
    }

    /**
     * @return The path under which Vaadin serves its views, empty when Vaadin serves the root
     */
    String getPrefix() {
        return prefix;
    }

    /**
     * Serves a request with the Vaadin servlet. Blocks while Vaadin reads the body and writes the response.
     *
     * @param request The request
     * @param body    Its body
     * @return The response
     */
    HttpResponse<Object> service(HttpRequest<?> request, AsyncRequestBody body) {
        String path = relativePath(request);
        String servletPath;
        @Nullable String pathInfo;
        if (prefix.isEmpty()) {
            servletPath = "";
            pathInfo = path;
        } else if (path.equals(prefix) || path.startsWith(prefix + PATH_SEPARATOR)) {
            servletPath = prefix;
            pathInfo = path.length() == prefix.length() ? null : path.substring(prefix.length());
        } else {
            // the frontend resources of Vaadin, under /VAADIN whatever the mapping of the views
            servletPath = VAADIN_PATH;
            pathInfo = path.substring(VAADIN_PATH.length());
        }
        try (CloseableByteBody byteBody = body.takeBody(); InputStream in = byteBody.toInputStream()) {
            NettyHttpServletRequest servletRequest = newRequest(request, in, servletPath, pathInfo);
            NettyHttpServletResponse servletResponse = new NettyHttpServletResponse();
            serve(servletRequest, servletResponse);
            return servletResponse.toHttpResponse();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ServletException e) {
            throw new IllegalStateException("Vaadin failed to serve " + path, e);
        }
    }

    /**
     * @param request A request of Vaadin
     * @return Its path below the context path of the server
     */
    String relativePath(HttpRequest<?> request) {
        String path = request.getPath();
        if (!contextPath.isEmpty() && (path.equals(contextPath) || path.startsWith(contextPath + PATH_SEPARATOR))) {
            String relative = path.substring(contextPath.length());
            return relative.isEmpty() ? PATH_SEPARATOR : relative;
        }
        return path;
    }

    private NettyHttpServletRequest newRequest(HttpRequest<?> request, InputStream in, String servletPath, @Nullable String pathInfo) {
        NettyHttpServletRequest servletRequest = new NettyHttpServletRequest(request, in, servletContext, sessionStore, servletPath, pathInfo);
        servletRequest.setSessionIdResolvers(sessionIdResolvers);
        servletRequest.setUserRoles(userRoles);
        return servletRequest;
    }

    /**
     * Serves a request with the servlet, initialized on the first request if needed. A body the response spooled to a
     * file is deleted if the servlet fails.
     */
    private void serve(NettyHttpServletRequest servletRequest, NettyHttpServletResponse servletResponse) throws IOException, ServletException {
        try {
            initServlet();
            servlet.service(servletRequest, servletResponse);
        } catch (IOException | ServletException | RuntimeException e) {
            servletResponse.discard();
            throw e;
        }
    }

    /**
     * Initializes the servlet once, at startup or on the first request.
     */
    private void initServlet() throws ServletException {
        if (!servletInitialized) {
            synchronized (this) {
                if (!servletInitialized) {
                    servlet.init(servletConfig);
                    servletInitialized = true;
                }
            }
        }
    }

    /**
     * @return Whether the servlet was initialized
     */
    boolean isServletInitialized() {
        return servletInitialized;
    }

    /**
     * A session of Micronaut was deleted or expired: the attributes bound to it are unbound, Vaadin's session among
     * them, which closes its UIs and destroys its session-scoped beans.
     *
     * @param event The event of the destroyed session
     */
    @EventListener
    void onSessionDestroyed(SessionDestroyedEvent event) {
        NettyHttpSession.destroyed(event.getSource(), sessionStore, servletContext);
    }

    @PreDestroy
    void destroy() {
        if (servletInitialized) {
            servlet.destroy();
        }
    }

    private static String contextPathOf(@Nullable String contextPath) {
        if (contextPath == null || contextPath.isEmpty() || PATH_SEPARATOR.equals(contextPath)) {
            return "";
        }
        String path = contextPath.startsWith(PATH_SEPARATOR) ? contextPath : PATH_SEPARATOR + contextPath;
        return path.endsWith(PATH_SEPARATOR) ? path.substring(0, path.length() - 1) : path;
    }

    private static String prefixOf(String mapping) {
        if ("/*".equals(mapping) || PATH_SEPARATOR.equals(mapping)) {
            return "";
        }
        if (!mapping.startsWith(PATH_SEPARATOR) || !mapping.endsWith("/*")) {
            throw new IllegalArgumentException("vaadin.url-mapping must be /* or a path ending with /*, such as /ui/*: " + mapping);
        }
        return mapping.substring(0, mapping.length() - 2);
    }
}
