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

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MediaType;
import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import io.micronaut.session.http.HttpSessionFilter;
import io.micronaut.session.http.CookieHttpSessionStrategy;
import io.micronaut.session.http.HttpSessionIdResolver;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.ReadListener;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConnection;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * A request of the servlet API over a request of Micronaut, with the parts of the API that Vaadin uses.
 * The body is read from a stream, on a thread that may block.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyHttpServletRequest implements HttpServletRequest {

    private static final long SESSION_DELETE_TIMEOUT_SECONDS = 5;

    private final HttpRequest<?> request;
    private final InputStream body;
    private final NettyServletContext servletContext;
    private final SessionStore<Session> sessionStore;
    private final String servletPath;
    private final @Nullable String pathInfo;
    private final Map<String, Object> attributes = new ConcurrentHashMap<>();
    private @Nullable String characterEncoding;
    private @Nullable NettyHttpSession session;
    private @Nullable Supplier<NettyAsyncContext> asyncContextFactory;
    private @Nullable NettyAsyncContext asyncContext;
    private @Nullable List<NettyPart> parts;
    private List<HttpSessionIdResolver> sessionIdResolvers = List.of();
    private List<VaadinUserRoles> userRoles = List.of();
    private @Nullable Map<String, List<String>> parameters;
    private boolean bodyRead;

    NettyHttpServletRequest(HttpRequest<?> request,
                            InputStream body,
                            NettyServletContext servletContext,
                            SessionStore<Session> sessionStore,
                            String servletPath,
                            @Nullable String pathInfo) {
        this.request = request;
        this.body = body;
        this.servletContext = servletContext;
        this.sessionStore = sessionStore;
        this.servletPath = servletPath;
        this.pathInfo = pathInfo;
        this.characterEncoding = request.getContentType().flatMap(MediaType::getCharset).map(Charset::name).orElse(null);
    }

    @Override
    public @Nullable String getAuthType() {
        return null;
    }

    @Override
    public Cookie @Nullable [] getCookies() {
        List<Cookie> cookies = request.getCookies().getAll().stream()
            .map(NettyHttpServletRequest::servletCookie)
            .toList();
        return cookies.isEmpty() ? null : cookies.toArray(Cookie[]::new);
    }

    private static Cookie servletCookie(io.micronaut.http.cookie.Cookie cookie) {
        Cookie servletCookie = new Cookie(cookie.getName(), cookie.getValue());
        // what the browser sent: a request cookie keeps its attributes, the secure flag among them
        servletCookie.setSecure(cookie.isSecure());
        servletCookie.setHttpOnly(cookie.isHttpOnly());
        return servletCookie;
    }

    @Override
    public long getDateHeader(String name) {
        return request.getHeaders().findDate(name).map(date -> date.toInstant().toEpochMilli()).orElse(-1L);
    }

    @Override
    public @Nullable String getHeader(String name) {
        return request.getHeaders().get(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        return Collections.enumeration(request.getHeaders().getAll(name));
    }

    @Override
    public Enumeration<String> getHeaderNames() {
        return Collections.enumeration(request.getHeaders().names());
    }

    @Override
    public int getIntHeader(String name) {
        String value = getHeader(name);
        return value == null ? -1 : Integer.parseInt(value);
    }

    @Override
    public String getMethod() {
        return request.getMethodName();
    }

    @Override
    public @Nullable String getPathInfo() {
        return pathInfo;
    }

    @Override
    public @Nullable String getPathTranslated() {
        return null;
    }

    @Override
    public String getContextPath() {
        return servletContext.getContextPath();
    }

    @Override
    public @Nullable String getQueryString() {
        return request.getUri().getRawQuery();
    }

    @Override
    public @Nullable String getRemoteUser() {
        Principal principal = getUserPrincipal();
        return principal == null ? null : principal.getName();
    }

    @Override
    public boolean isUserInRole(String role) {
        if (getUserPrincipal() == null) {
            return false;
        }
        for (VaadinUserRoles roles : userRoles) {
            if (roles.isUserInRole(request, role)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public @Nullable Principal getUserPrincipal() {
        return request.getUserPrincipal().orElse(null);
    }

    @Override
    public @Nullable String getRequestedSessionId() {
        RequestedSessionId requested = requestedSessionId();
        return requested == null ? null : requested.id();
    }

    /**
     * @return The session the client asked for, which may have expired: not the current session
     */
    private @Nullable RequestedSessionId requestedSessionId() {
        for (HttpSessionIdResolver resolver : sessionIdResolvers) {
            List<String> ids = resolver.resolveIds(request);
            if (!ids.isEmpty()) {
                return new RequestedSessionId(ids.getFirst(), resolver instanceof CookieHttpSessionStrategy);
            }
        }
        return null;
    }

    @Override
    public String getRequestURI() {
        return request.getUri().getRawPath();
    }

    @Override
    public StringBuffer getRequestURL() {
        return new StringBuffer(getScheme()).append("://").append(host()).append(getRequestURI());
    }

    @Override
    public String getServletPath() {
        return servletPath;
    }

    @Override
    public @Nullable HttpSession getSession(boolean create) {
        if (session == null) {
            Session existing = currentSession().orElse(null);
            if (existing == null) {
                if (!create) {
                    return null;
                }
                existing = sessionStore.newSession();
                // Micronaut Session's filter saves the session and writes its cookie with the response
                request.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, existing);
            }
            session = new NettyHttpSession(existing, sessionStore, servletContext, this::sessionInvalidated);
        }
        return session;
    }

    @Override
    public HttpSession getSession() {
        return Objects.requireNonNull(getSession(true), "No session");
    }

    @Override
    public String changeSessionId() {
        Session old = currentSession().orElse(null);
        if (old == null) {
            throw new IllegalStateException("No session is associated with this request");
        }
        Session next = sessionStore.newSession();
        next.setMaxInactiveInterval(old.getMaxInactiveInterval());
        for (String name : old.names()) {
            old.get(name).ifPresent(value -> next.put(name, value));
        }
        // mark the old session as migrated so its deletion does not unbind attributes kept by the new session
        boolean marked = NettyHttpSession.markMigrated(old);
        try {
            deleteReplacedSession(old.getId());
        } catch (RuntimeException e) {
            // the request keeps its old session, which still unbinds its attributes when it is destroyed
            if (marked) {
                NettyHttpSession.unmarkMigrated(old);
            }
            throw e;
        }
        request.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, next);
        if (session != null) {
            session.replace(next);
        }
        return next.getId();
    }

    /**
     * Deletes the session whose id was changed and waits until the store did so. This never runs on an event loop:
     * servlets are called on the Vaadin executor.
     *
     * @param id The id of the replaced session
     */
    private void deleteReplacedSession(String id) {
        try {
            boolean deleted = sessionStore.deleteSession(id).get(SESSION_DELETE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!deleted && sessionStore.findSession(id).get(SESSION_DELETE_TIMEOUT_SECONDS, TimeUnit.SECONDS).isPresent()) {
                throw new IllegalStateException("The session store did not delete the session whose id was changed");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while deleting the session whose id was changed", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("The session store did not delete the session whose id was changed", e);
        }
    }

    @Override
    public boolean isRequestedSessionIdValid() {
        String requested = getRequestedSessionId();
        return requested != null && currentSession().map(current -> current.getId().equals(requested)).orElse(false);
    }

    @Override
    public boolean isRequestedSessionIdFromCookie() {
        // the cookie of Micronaut Session holds the identifier encoded: its resolver decodes it
        RequestedSessionId requested = requestedSessionId();
        return requested != null && requested.fromCookie();
    }

    @Override
    public boolean isRequestedSessionIdFromURL() {
        return false;
    }

    @Override
    public boolean authenticate(HttpServletResponse response) {
        throw unsupported();
    }

    @Override
    public void login(String username, String password) {
        throw unsupported();
    }

    @Override
    public void logout() {
        throw unsupported();
    }

    /**
     * @param parts The parts of the multipart request, read before the servlet handles it
     */
    void setParts(List<NettyPart> parts) {
        this.parts = parts;
        this.parameters = null;
    }

    @Override
    public Collection<Part> getParts() throws ServletException {
        if (parts == null) {
            throw new ServletException("The request is not a multipart request");
        }
        return List.copyOf(parts);
    }

    @Override
    public @Nullable Part getPart(String name) throws ServletException {
        for (Part part : getParts()) {
            if (part.getName().equals(name)) {
                return part;
            }
        }
        return null;
    }

    @Override
    public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass) {
        throw unsupported();
    }

    @Override
    public @Nullable Object getAttribute(String name) {
        return attributes.get(name);
    }

    @Override
    public Enumeration<String> getAttributeNames() {
        return Collections.enumeration(attributes.keySet());
    }

    @Override
    public @Nullable String getCharacterEncoding() {
        return characterEncoding;
    }

    @Override
    public void setCharacterEncoding(String encoding) {
        this.characterEncoding = encoding;
    }

    @Override
    public int getContentLength() {
        long length = getContentLengthLong();
        return length > Integer.MAX_VALUE ? -1 : (int) length;
    }

    @Override
    public long getContentLengthLong() {
        return request.getContentLength();
    }

    @Override
    public @Nullable String getContentType() {
        return request.getHeaders().get(HttpHeaders.CONTENT_TYPE);
    }

    @Override
    public ServletInputStream getInputStream() {
        bodyRead = true;
        return new ServletInputStream() {
            private boolean finished;

            @Override
            public boolean isFinished() {
                return finished;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener readListener) {
                throw unsupported();
            }

            @Override
            public int read() throws IOException {
                int read = body.read();
                finished = read == -1;
                return read;
            }

            @Override
            public int read(byte[] bytes, int offset, int length) throws IOException {
                int read = body.read(bytes, offset, length);
                finished = read == -1;
                return read;
            }
        };
    }

    @Override
    public @Nullable String getParameter(String name) {
        List<String> values = parameters().get(name);
        return values == null ? null : values.getFirst();
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return Collections.enumeration(parameters().keySet());
    }

    @Override
    public String @Nullable [] getParameterValues(String name) {
        List<String> values = parameters().get(name);
        return values == null ? null : values.toArray(String[]::new);
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> map = new LinkedHashMap<>();
        parameters().forEach((name, values) -> map.put(name, values.toArray(String[]::new)));
        return map;
    }

    /**
     * @return The parameters of the query, followed by the fields of a form: those of a URL-encoded body, unless the
     * servlet read the body itself, or the parts of a multipart form without a file name
     */
    private Map<String, List<String>> parameters() {
        Map<String, List<String>> current = parameters;
        if (current == null) {
            current = new LinkedHashMap<>();
            for (String name : request.getParameters().names()) {
                current.put(name, new ArrayList<>(request.getParameters().getAll(name)));
            }
            if (parts != null) {
                for (NettyPart part : parts) {
                    if (part.getSubmittedFileName() == null) {
                        current.computeIfAbsent(part.getName(), _ -> new ArrayList<>()).add(fieldValue(part));
                    }
                }
            }
            if (!bodyRead && isPostedForm()) {
                readForm(current);
            }
            parameters = current;
        }
        return current;
    }

    private String fieldValue(NettyPart part) {
        Charset charset = part.charset().orElseGet(() -> characterEncoding == null ? StandardCharsets.UTF_8 : Charset.forName(characterEncoding));
        try (InputStream in = part.getInputStream()) {
            return new String(in.readAllBytes(), charset);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the form field " + part.getName(), e);
        }
    }

    private boolean isPostedForm() {
        // as in the servlet specification, only the form of a POST is parsed: the body of a PUT stays for its handler
        return HttpMethod.POST.equals(request.getMethod()) && request.getContentType()
            .map(type -> MediaType.APPLICATION_FORM_URLENCODED_TYPE.getName().equalsIgnoreCase(type.getName()))
            .orElse(false);
    }

    private void readForm(Map<String, List<String>> parameters) {
        bodyRead = true;
        Charset charset = characterEncoding == null ? StandardCharsets.UTF_8 : Charset.forName(characterEncoding);
        String form;
        try {
            form = new String(body.readAllBytes(), charset);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the form of the request", e);
        }
        for (String field : form.split("&")) {
            if (field.isEmpty()) {
                continue;
            }
            int equals = field.indexOf('=');
            String name = URLDecoder.decode(equals < 0 ? field : field.substring(0, equals), charset);
            String value = equals < 0 ? "" : URLDecoder.decode(field.substring(equals + 1), charset);
            parameters.computeIfAbsent(name, _ -> new ArrayList<>()).add(value);
        }
    }

    @Override
    public String getProtocol() {
        return switch (request.getHttpVersion()) {
            case HTTP_1_0 -> "HTTP/1.0";
            case HTTP_2_0 -> "HTTP/2.0";
            default -> "HTTP/1.1";
        };
    }

    @Override
    public String getScheme() {
        return request.isSecure() ? "https" : "http";
    }

    @Override
    public String getServerName() {
        String name = request.getServerName();
        return name == null ? request.getServerAddress().getHostString() : name;
    }

    @Override
    public int getServerPort() {
        return request.getServerAddress().getPort();
    }

    @Override
    public BufferedReader getReader() {
        Charset charset = characterEncoding == null ? StandardCharsets.UTF_8 : Charset.forName(characterEncoding);
        return new BufferedReader(new InputStreamReader(getInputStream(), charset));
    }

    @Override
    public String getRemoteAddr() {
        InetSocketAddress address = request.getRemoteAddress();
        return address.getAddress() == null ? address.getHostString() : address.getAddress().getHostAddress();
    }

    @Override
    public String getRemoteHost() {
        return request.getRemoteAddress().getHostString();
    }

    @Override
    public void setAttribute(String name, @Nullable Object value) {
        if (value == null) {
            attributes.remove(name);
        } else {
            attributes.put(name, value);
        }
    }

    @Override
    public void removeAttribute(String name) {
        attributes.remove(name);
    }

    @Override
    public Locale getLocale() {
        return request.getLocale().orElse(Locale.getDefault());
    }

    /**
     * The locales of the {@code Accept-Language} header, in the order of preference of the client, or the locale
     * of {@link #getLocale()} when the header names none.
     */
    @Override
    public Enumeration<Locale> getLocales() {
        // each language with its weight, in the order of the header: the sort keeps that order for equal weights
        List<Map.Entry<Locale, Double>> languages = new ArrayList<>();
        for (String header : request.getHeaders().getAll(HttpHeaders.ACCEPT_LANGUAGE)) {
            for (String language : header.split(",")) {
                String[] parts = language.split(";");
                String tag = parts[0].trim();
                double weight = weight(parts);
                if (!tag.isEmpty() && !"*".equals(tag) && weight > 0) {
                    languages.add(Map.entry(Locale.forLanguageTag(tag), weight));
                }
            }
        }
        languages.sort(Map.Entry.<Locale, Double>comparingByValue().reversed());
        List<Locale> locales = languages.stream().map(Map.Entry::getKey).distinct().toList();
        return Collections.enumeration(locales.isEmpty() ? List.of(getLocale()) : locales);
    }

    /**
     * The weight of a language of {@code Accept-Language}: its {@code q} parameter, 1 without one, and 0, which
     * excludes the language, when the parameter is malformed.
     */
    private static double weight(String[] parts) {
        for (int i = 1; i < parts.length; i++) {
            String parameter = parts[i].trim();
            if (parameter.startsWith("q=")) {
                try {
                    return Double.parseDouble(parameter.substring(2));
                } catch (NumberFormatException _) {
                    return 0;
                }
            }
        }
        return 1;
    }

    @Override
    public boolean isSecure() {
        return request.isSecure();
    }

    @Override
    public @Nullable RequestDispatcher getRequestDispatcher(String path) {
        return null;
    }

    @Override
    public int getRemotePort() {
        return request.getRemoteAddress().getPort();
    }

    @Override
    public String getLocalName() {
        return request.getServerAddress().getHostString();
    }

    @Override
    public String getLocalAddr() {
        InetSocketAddress address = request.getServerAddress();
        return address.getAddress() == null ? address.getHostString() : address.getAddress().getHostAddress();
    }

    @Override
    public int getLocalPort() {
        return request.getServerAddress().getPort();
    }

    @Override
    public ServletContext getServletContext() {
        return servletContext;
    }

    /**
     * Makes the request support the asynchronous servlet API.
     *
     * @param factory Creates its asynchronous context
     */
    void setAsyncContextFactory(Supplier<NettyAsyncContext> factory) {
        this.asyncContextFactory = factory;
    }

    @Override
    public AsyncContext startAsync() {
        NettyAsyncContext context = startedAsyncContext();
        context.useOriginals();
        return context;
    }

    @Override
    public AsyncContext startAsync(ServletRequest servletRequest, ServletResponse servletResponse) {
        // the pair the application gives, which may wrap the originals
        NettyAsyncContext context = startedAsyncContext();
        context.use(servletRequest, servletResponse);
        return context;
    }

    private NettyAsyncContext startedAsyncContext() {
        if (asyncContextFactory == null) {
            throw new IllegalStateException("The request is not asynchronous");
        }
        if (asyncContext != null) {
            // as the servlet specification requires: the request is never dispatched again, so it starts once
            throw new IllegalStateException("The request is already asynchronous");
        }
        NettyAsyncContext context = asyncContextFactory.get();
        asyncContext = context;
        return context;
    }

    @Override
    public boolean isAsyncStarted() {
        return asyncContext != null;
    }

    @Override
    public boolean isAsyncSupported() {
        return asyncContextFactory != null;
    }

    @Override
    public AsyncContext getAsyncContext() {
        if (asyncContext == null) {
            throw new IllegalStateException("The request is not asynchronous");
        }
        return asyncContext;
    }

    /**
     * @return The asynchronous context, if the servlet started one
     */
    @Nullable NettyAsyncContext asyncContext() {
        return asyncContext;
    }

    @Override
    public DispatcherType getDispatcherType() {
        return DispatcherType.REQUEST;
    }

    @Override
    public String getRequestId() {
        return Integer.toHexString(System.identityHashCode(request));
    }

    @Override
    public String getProtocolRequestId() {
        return "";
    }

    @Override
    public ServletConnection getServletConnection() {
        throw unsupported();
    }

    /**
     * @param resolvers The resolvers of the ID of the session that the client asks for
     */
    void setSessionIdResolvers(List<HttpSessionIdResolver> resolvers) {
        this.sessionIdResolvers = List.copyOf(resolvers);
    }

    /**
     * @param roles The sources of the roles of the user
     */
    void setUserRoles(List<VaadinUserRoles> roles) {
        this.userRoles = List.copyOf(roles);
    }

    /**
     * The session was invalidated: the request forgets it, and Micronaut Session does not save it again.
     */
    private void sessionInvalidated() {
        session = null;
        request.getAttributes().remove(HttpSessionFilter.SESSION_ATTRIBUTE);
    }

    private Optional<Session> currentSession() {
        return request.getAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, Session.class);
    }

    private String host() {
        String host = request.getHeaders().get(HttpHeaders.HOST);
        return host == null ? getServerName() + ":" + getServerPort() : host;
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("Not supported by Vaadin on the Netty server of Micronaut");
    }

    /**
     * The identifier of the session a client asked for.
     *
     * @param id         The identifier
     * @param fromCookie Whether it came from the cookie of Micronaut Session
     */
    private record RequestedSessionId(String id, boolean fromCookie) {
    }
}
