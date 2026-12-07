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
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.MutableHttpResponse;
import io.micronaut.http.simple.SimpleHttpResponseFactory;
import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import io.micronaut.session.http.HttpSessionFilter;
import io.micronaut.session.http.HttpSessionIdEncoder;
import io.micronaut.session.http.HttpSessionIdResolver;
import jakarta.inject.Singleton;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;
import java.util.Optional;

/**
 * Finds the Micronaut session of a Vaadin request on a servlet container, as Micronaut Session's filter does
 * for Micronaut's own routes, so that authentication kept in the session, with
 * {@code micronaut.security.authentication=session}, reaches Vaadin's requests too. As that filter does, it
 * encodes the session ID in each response again, so that a session cookie with a maximum age is renewed
 * while the user is active in Vaadin only.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
@Requires(classes = {SessionStore.class, VaadinAuthenticationFilter.class})
@Requires(beans = SessionStore.class)
final class VaadinSessionResolver {

    private static final SimpleHttpResponseFactory RESPONSES = new SimpleHttpResponseFactory();

    private final SessionStore<Session> sessionStore;
    private final List<HttpSessionIdResolver> idResolvers;
    private final List<HttpSessionIdEncoder> idEncoders;

    VaadinSessionResolver(SessionStore<Session> sessionStore,
                          List<HttpSessionIdResolver> idResolvers,
                          List<HttpSessionIdEncoder> idEncoders) {
        this.sessionStore = sessionStore;
        this.idResolvers = idResolvers;
        this.idEncoders = idEncoders;
    }

    /**
     * Adds the session of the request, when it has one that has not expired, to its attributes, and encodes
     * its ID in the response.
     *
     * @param request The request, as the authentication fetchers see it
     * @param response The servlet response, which has not been committed
     * @throws IllegalArgumentException If a session ID of the request is malformed
     */
    void attachSession(MutableHttpRequest<?> request, HttpServletResponse response) {
        for (HttpSessionIdResolver resolver : idResolvers) {
            for (String id : resolver.resolveIds(request)) {
                Optional<Session> session = sessionStore.findSession(id).join();
                if (session.isPresent() && !session.get().isExpired()) {
                    request.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, session.get());
                    encodeSession(request, session.get(), response);
                    return;
                }
            }
        }
    }

    /**
     * Copies the headers the session ID encoders set, such as the session cookie, to the servlet response.
     */
    private void encodeSession(HttpRequest<?> request, Session session, HttpServletResponse response) {
        MutableHttpResponse<?> encoded = RESPONSES.ok(null);
        for (HttpSessionIdEncoder encoder : idEncoders) {
            encoder.encodeId(request, encoded, session);
        }
        HttpHeaders headers = encoded.getHeaders();
        for (String name : headers.names()) {
            for (String value : headers.getAll(name)) {
                response.addHeader(name, value);
            }
        }
    }
}
