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

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.VaadinSession;
import io.micronaut.security.authentication.Authentication;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.security.Principal;
import java.util.Optional;

/**
 * The user of the current Vaadin request, for views and the beans they use: who is signed in, with which
 * roles, and how to sign out.
 *
 * <pre>{@code
 * public AdminView(AuthenticationContext authentication) {
 *     add(new Span("Hello " + authentication.getName().orElse("")),
 *         new Button("Log out", event -> authentication.logout()));
 * }
 * }</pre>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
public class AuthenticationContext {

    private static final String PATH_SEPARATOR = "/";
    // a form, so that the browser posts and follows the redirect of the endpoint
    private static final String SUBMIT_LOGOUT = "const form = document.createElement('form');"
        + " form.method = 'POST'; form.action = $0; document.body.appendChild(form); form.submit();";

    private final VaadinSecurityConfiguration configuration;

    /**
     * @param configuration The configuration of the access control
     */
    public AuthenticationContext(VaadinSecurityConfiguration configuration) {
        this.configuration = configuration;
    }

    /**
     * @return The authentication of the user of the current request, if the user is signed in
     */
    public Optional<Authentication> getAuthentication() {
        VaadinRequest request = VaadinRequest.getCurrent();
        if (request != null && request.getUserPrincipal() instanceof Authentication authentication) {
            return Optional.of(authentication);
        }
        return Optional.empty();
    }

    /**
     * @return Whether the user of the current request is signed in: with Micronaut Security, or by the servlet container
     */
    public boolean isAuthenticated() {
        return principal().isPresent();
    }

    /**
     * @return The name of the signed in user, whoever authenticated it
     */
    public Optional<String> getName() {
        return principal().map(Principal::getName);
    }

    /**
     * @param role A role
     * @return Whether the signed in user has the role
     */
    public boolean hasRole(String role) {
        Optional<Authentication> authentication = getAuthentication();
        if (authentication.isPresent()) {
            return authentication.get().getRoles().contains(role);
        }
        // a user that the servlet container authenticated has the roles the container knows, as for the access control
        VaadinRequest request = VaadinRequest.getCurrent();
        return request != null && request.getUserPrincipal() != null && request.isUserInRole(role);
    }

    /**
     * Signs the user out: the browser posts to the logout endpoint of Micronaut Security,
     * {@code vaadin.security.logout-path} below the context path of the application, which ends the authentication and
     * redirects. The endpoint takes a {@code POST}, as Micronaut Security does by default.
     */
    public void logout() {
        UI ui = UI.getCurrentOrThrow();
        ui.getPage().executeJs(SUBMIT_LOGOUT, logoutUrl(contextPath(ui), configuration.getLogoutPath()));
        VaadinSession session = ui.getSession();
        if (session != null) {
            session.close();
        }
    }

    /**
     * @param ui The UI that signs out
     * @return The context path of the application, from the current request, or from the servlet context of the
     *         session of the UI when there is no request, as in a background {@code UI.access} callback
     */
    static @Nullable String contextPath(UI ui) {
        VaadinRequest request = VaadinRequest.getCurrent();
        if (request != null) {
            return request.getContextPath();
        }
        VaadinSession session = ui.getSession();
        if (session != null && session.getService().getContext() instanceof VaadinServletContext context) {
            return context.getContext().getContextPath();
        }
        return null;
    }

    /**
     * @param contextPath The context path of the application, if known
     * @param logoutPath  The path of the logout endpoint
     * @return The URL of the logout endpoint, below the context path of the application
     */
    static String logoutUrl(@Nullable String contextPath, String logoutPath) {
        if (contextPath == null || contextPath.isEmpty() || PATH_SEPARATOR.equals(contextPath) || !logoutPath.startsWith(PATH_SEPARATOR)) {
            return logoutPath;
        }
        return contextPath + logoutPath;
    }

    private static Optional<Principal> principal() {
        VaadinRequest request = VaadinRequest.getCurrent();
        return request == null ? Optional.empty() : Optional.ofNullable(request.getUserPrincipal());
    }
}
