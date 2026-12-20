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
package io.micronaut.vaadin.security;

import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.simple.SimpleHttpRequest;
import io.micronaut.security.authentication.Authentication;
import io.micronaut.security.filters.AuthenticationFetcher;
import io.micronaut.vaadin.servlet.VaadinServletFilter;
import jakarta.inject.Singleton;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.security.Principal;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Authenticates the requests of Vaadin on a servlet container with the authentication fetchers of
 * Micronaut Security, which only run for Micronaut's own routes there, and makes the
 * {@link Authentication} the principal of the request, with its roles.
 *
 * <p>The fetchers see the method, URI, headers and cookies of the request, and its Micronaut session when
 * Micronaut Session is present: HTTP Basic, a token in a cookie or a header, or an authentication kept in
 * the session.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
@Requires(classes = VaadinServletFilter.class)
@Requires(beans = VaadinSecurityConfiguration.class)
final class VaadinAuthenticationFilter implements VaadinServletFilter {

    private static final Logger LOG = LoggerFactory.getLogger(VaadinAuthenticationFilter.class);

    private final List<AuthenticationFetcher<HttpRequest<?>>> fetchers;
    private final @Nullable VaadinSessionResolver sessionResolver;

    VaadinAuthenticationFilter(List<AuthenticationFetcher<HttpRequest<?>>> fetchers, @Nullable VaadinSessionResolver sessionResolver) {
        this.fetchers = fetchers;
        this.sessionResolver = sessionResolver;
    }

    @Override
    public void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (fetchers.isEmpty() || isStaticVaadinAsset(request)) {
            chain.doFilter(request, response);
            return;
        }
        MutableHttpRequest<?> micronautRequest = toMicronautRequest(request);
        if (sessionResolver != null) {
            try {
                sessionResolver.attachSession(micronautRequest, response);
            } catch (IllegalArgumentException _) {
                // a malformed session ID: Micronaut Session's filter answers with 400 too
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
        }
        Authentication authentication = authenticate(micronautRequest);
        chain.doFilter(authentication == null ? request : new AuthenticatedRequest(request, authentication), response);
    }

    private static boolean isStaticVaadinAsset(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        if (requestUri == null) {
            return false;
        }
        String contextPath = request.getContextPath();
        String path = (contextPath != null && !contextPath.isEmpty() && requestUri.startsWith(contextPath))
            ? requestUri.substring(contextPath.length())
            : requestUri;
        return VaadinSecurityRule.isStaticVaadinPath(path);
    }

    private @Nullable Authentication authenticate(MutableHttpRequest<?> micronautRequest) {
        for (AuthenticationFetcher<HttpRequest<?>> fetcher : fetchers) {
            try {
                Authentication authentication = first(fetcher.fetchAuthentication(micronautRequest));
                if (authentication != null) {
                    return authentication;
                }
            } catch (RuntimeException e) {
                LOG.debug("Authentication fetcher {} failed for {}", fetcher.getClass().getName(), micronautRequest.getPath(), e);
            }
        }
        return null;
    }

    /**
     * Waits for the first value of a publisher: the request runs on a thread of the servlet container,
     * which may block.
     */
    private static <T> @Nullable T first(Publisher<T> publisher) {
        CompletableFuture<@Nullable T> result = new CompletableFuture<>();
        publisher.subscribe(new Subscriber<T>() {
            private @Nullable Subscription subscription;

            @Override
            public void onSubscribe(Subscription s) {
                subscription = s;
                s.request(1);
            }

            @Override
            public void onNext(T value) {
                result.complete(value);
                if (subscription != null) {
                    subscription.cancel();
                }
            }

            @Override
            public void onError(Throwable error) {
                result.completeExceptionally(error);
            }

            @Override
            public void onComplete() {
                result.complete(null);
            }
        });
        return result.join();
    }

    private static MutableHttpRequest<?> toMicronautRequest(HttpServletRequest request) {
        MutableHttpRequest<Object> micronautRequest = new SimpleHttpRequest<>(HttpMethod.parse(request.getMethod()), LocalUri.of(request.getContextPath(), request.getServletPath(), request.getPathInfo(), request.getQueryString()), null) {
            @Override
            public boolean isSecure() {
                // the URI is relative: the session cookie is secure when the request is
                return request.isSecure();
            }
        };
        for (String name : Collections.list(request.getHeaderNames())) {
            for (String value : Collections.list(request.getHeaders(name))) {
                micronautRequest.getHeaders().add(name, value);
            }
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                micronautRequest.cookie(io.micronaut.http.cookie.Cookie.of(cookie.getName(), cookie.getValue()));
            }
        }
        return micronautRequest;
    }

    /**
     * A request whose principal is the authentication of Micronaut Security.
     */
    private static final class AuthenticatedRequest extends HttpServletRequestWrapper {

        private final Authentication authentication;

        AuthenticatedRequest(HttpServletRequest request, Authentication authentication) {
            super(request);
            this.authentication = authentication;
        }

        @Override
        public Principal getUserPrincipal() {
            return authentication;
        }

        @Override
        public String getRemoteUser() {
            return authentication.getName();
        }

        @Override
        public boolean isUserInRole(String role) {
            return authentication.getRoles().contains(role);
        }
    }
}
