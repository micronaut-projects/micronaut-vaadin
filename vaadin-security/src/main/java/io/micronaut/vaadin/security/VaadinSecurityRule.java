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
import io.micronaut.core.async.publisher.Publishers;
import io.micronaut.core.util.StringUtils;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.security.authentication.Authentication;
import io.micronaut.security.rules.ConfigurationInterceptUrlMapRule;
import io.micronaut.security.rules.SecurityRule;
import io.micronaut.security.rules.SecurityRuleResult;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.web.router.RouteAttributes;
import io.micronaut.web.router.RouteMatch;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

/**
 * Allows Vaadin's own static assets and push endpoint ahead of user {@code intercept-url-map} rules so
 * catch-all rules such as {@code /** -> isAuthenticated()} do not block the browser bundle, themes, or
 * Atmosphere push transport, while view and route access remains governed by Vaadin and Micronaut Security.
 *
 * <p>Only requests whose matched route is one of Vaadin's own routes are allowed, with the methods Vaadin serves
 * them with: the routes of the application, wherever they are mapped, stay with the other rules. On a servlet
 * container, Vaadin's requests do not pass through Micronaut Security's filter, so this rule allows nothing.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
@Requires(beans = VaadinSecurityConfiguration.class)
@Requires(property = VaadinSecurityConfiguration.PREFIX + ".enabled", notEquals = StringUtils.FALSE, defaultValue = StringUtils.TRUE)
final class VaadinSecurityRule implements SecurityRule<HttpRequest<?>> {

    /**
     * Ordered ahead of {@link ConfigurationInterceptUrlMapRule#ORDER}.
     */
    public static final int ORDER = ConfigurationInterceptUrlMapRule.ORDER - 100;

    private static final String PATH_SEPARATOR = "/";
    private static final String VAADIN_STATIC_PREFIX = "/VAADIN/static/";
    private static final String VAADIN_BUILD_PREFIX = "/VAADIN/build/";
    private static final String VAADIN_THEMES_PREFIX = "/VAADIN/themes/";
    private static final String VAADIN_PUSH_PATH = "/VAADIN/push";

    private final String contextPath;
    private final String prefix;
    private final @Nullable VaadinRoutes vaadinRoutes;

    VaadinSecurityRule(VaadinConfigurationProperties vaadinConfiguration,
                       @Nullable HttpServerConfiguration serverConfiguration,
                       @Nullable VaadinRoutes vaadinRoutes) {
        this.vaadinRoutes = vaadinRoutes;
        this.contextPath = contextPathOf(serverConfiguration == null ? null : serverConfiguration.getContextPath());
        this.prefix = prefixOf(vaadinConfiguration.getUrlMapping());
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public Publisher<SecurityRuleResult> check(@Nullable HttpRequest<?> request, @Nullable Authentication authentication) {
        if (request == null || !isVaadinRoute(request)) {
            return Publishers.just(SecurityRuleResult.UNKNOWN);
        }
        String path = relativePath(request.getPath());
        if ((isStaticVaadinPath(path) && isReadMethod(request.getMethod())) || isPushPath(path)) {
            return Publishers.just(SecurityRuleResult.ALLOWED);
        }
        return Publishers.just(SecurityRuleResult.UNKNOWN);
    }

    private boolean isVaadinRoute(HttpRequest<?> request) {
        if (vaadinRoutes == null) {
            return false;
        }
        RouteMatch<?> routeMatch = RouteAttributes.getRouteMatch(request).orElse(null);
        return routeMatch != null && vaadinRoutes.isVaadinRoute(routeMatch);
    }

    private static boolean isReadMethod(HttpMethod method) {
        return method == HttpMethod.GET || method == HttpMethod.HEAD;
    }

    static boolean isStaticVaadinPath(String path) {
        return path.startsWith(VAADIN_STATIC_PREFIX)
            || path.startsWith(VAADIN_BUILD_PREFIX)
            || path.startsWith(VAADIN_THEMES_PREFIX);
    }

    private boolean isPushPath(String path) {
        return VAADIN_PUSH_PATH.equals(path) || (!prefix.isEmpty() && (prefix + VAADIN_PUSH_PATH).equals(path));
    }

    private String relativePath(String path) {
        if (!contextPath.isEmpty() && (path.equals(contextPath) || path.startsWith(contextPath + PATH_SEPARATOR))) {
            String relative = path.substring(contextPath.length());
            return relative.isEmpty() ? PATH_SEPARATOR : relative;
        }
        return path;
    }

    private static String contextPathOf(@Nullable String contextPath) {
        if (contextPath == null || contextPath.isEmpty() || PATH_SEPARATOR.equals(contextPath)) {
            return "";
        }
        String normalized = contextPath.startsWith(PATH_SEPARATOR) ? contextPath : PATH_SEPARATOR + contextPath;
        return normalized.endsWith(PATH_SEPARATOR) ? normalized.substring(0, normalized.length() - 1) : normalized;
    }

    private static String prefixOf(String mapping) {
        if ("/*".equals(mapping) || PATH_SEPARATOR.equals(mapping)) {
            return "";
        }
        return mapping.substring(0, mapping.length() - 2);
    }
}
