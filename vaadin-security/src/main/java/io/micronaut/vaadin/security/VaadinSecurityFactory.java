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

import com.vaadin.flow.component.Component;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.NotFoundException;
import com.vaadin.flow.router.RouteConfiguration;
import com.vaadin.flow.server.RouteRegistry;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.auth.AccessAnnotationChecker;
import com.vaadin.flow.server.auth.AnnotatedViewAccessChecker;
import com.vaadin.flow.server.auth.DefaultAccessCheckDecisionResolver;
import com.vaadin.flow.server.auth.NavigationAccessChecker;
import com.vaadin.flow.server.auth.NavigationAccessControl;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.util.StringUtils;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * The access control of Vaadin views: by default, the views are checked against their annotations,
 * {@code @AnonymousAllowed}, {@code @PermitAll}, {@code @RolesAllowed} and {@code @DenyAll}, and a view
 * without one is denied. Define a {@link NavigationAccessControl} bean to replace it, or
 * {@link NavigationAccessChecker} beans to add checks.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Factory
@Requires(property = VaadinSecurityConfiguration.PREFIX + ".enabled", notEquals = StringUtils.FALSE, defaultValue = StringUtils.TRUE)
public class VaadinSecurityFactory {

    /**
     * @return Checks the access annotations of a view
     */
    @Singleton
    @Requires(missingBeans = AccessAnnotationChecker.class)
    AccessAnnotationChecker accessAnnotationChecker() {
        return new AccessAnnotationChecker();
    }

    /**
     * @param accessAnnotationChecker Checks the access annotations of a view
     * @return Checks the access to views with their annotations
     */
    @Singleton
    @Requires(missingBeans = AnnotatedViewAccessChecker.class)
    AnnotatedViewAccessChecker annotatedViewAccessChecker(AccessAnnotationChecker accessAnnotationChecker) {
        return new AnnotatedViewAccessChecker(accessAnnotationChecker);
    }

    /**
     * @param checkers      The access checkers
     * @param configuration The configuration of the access control
     * @return The access control of the views
     */
    @Singleton
    @Requires(missingBeans = NavigationAccessControl.class)
    NavigationAccessControl navigationAccessControl(List<NavigationAccessChecker> checkers,
                                                    VaadinSecurityConfiguration configuration) {
        return new ConfiguredNavigationAccessControl(checkers, configuration.getLoginView());
    }

    /**
     * @param accessControl The access control of the views
     * @return Checks every navigation of every UI
     */
    @Singleton
    VaadinServiceInitListener navigationAccessControlInitializer(NavigationAccessControl accessControl) {
        return event -> event.getSource().addUIInitListener(uiEvent -> uiEvent.getUI().addBeforeEnterListener(accessControl));
    }

    /**
     * The access control this factory makes, with the login view of the configuration: a path, resolved against the routes
     * Vaadin has registered at the first navigation.
     */
    private static final class ConfiguredNavigationAccessControl extends MicronautNavigationAccessControl {

        private final @Nullable String loginPath;
        // guarded by this
        private boolean loginViewResolved;

        ConfiguredNavigationAccessControl(List<NavigationAccessChecker> checkers, @Nullable String loginPath) {
            super(checkers, new DefaultAccessCheckDecisionResolver());
            this.loginPath = loginPath;
        }

        @Override
        public void beforeEnter(BeforeEnterEvent event) {
            resolveLoginView(event.getUI().getInternals().getRouter().getRegistry());
            super.beforeEnter(event);
        }

        /**
         * Sets the view registered at the login path, with the route prefixes of its layouts, as the login view:
         * Vaadin navigates to it, rather than reloading the page. A path that is not a route of Vaadin stays a URL,
         * to which the browser goes. So does the path of a view whose route has parameters, which navigating to
         * the view would lose.
         */
        private synchronized void resolveLoginView(RouteRegistry registry) {
            if (loginPath == null || loginViewResolved) {
                return;
            }
            loginViewResolved = true;
            String path = trimSlashes(loginPath);
            RouteConfiguration routes = RouteConfiguration.forRegistry(registry);
            Optional<Class<? extends Component>> view = routes.getRoute(path);
            if (view.isPresent() && path.equals(urlOf(routes, view.get()))) {
                setLoginView(view.get());
            } else {
                setLoginView(loginPath);
            }
        }

        /**
         * @return The URL of a view, without the parameters it may need, or {@code null} if its route needs some
         */
        private static @Nullable String urlOf(RouteConfiguration routes, Class<? extends Component> view) {
            try {
                return routes.getUrl(view);
            } catch (NotFoundException | IllegalArgumentException _) {
                return null;
            }
        }

        private static String trimSlashes(String path) {
            int start = 0;
            int end = path.length();
            while (start < end && path.charAt(start) == '/') {
                start++;
            }
            while (end > start && path.charAt(end - 1) == '/') {
                end--;
            }
            return path.substring(start, end);
        }
    }
}
