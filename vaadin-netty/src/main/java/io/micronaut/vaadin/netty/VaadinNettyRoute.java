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

import io.micronaut.core.annotation.AnnotationMetadataProvider;
import io.micronaut.core.annotation.Internal;
import io.micronaut.web.router.MethodBasedRouteInfo;
import io.micronaut.web.router.RouteInfo;
import io.micronaut.web.router.RouteMatch;

/**
 * Identifies the routes of Vaadin on Netty: the element of the routes that {@link VaadinNettyRoutes} adds, and the
 * push WebSocket endpoint. Modules such as the Vaadin security module tell Vaadin's requests from those of the
 * application by their matched route.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class VaadinNettyRoute implements AnnotationMetadataProvider {

    /**
     * The element of the routes of Vaadin, see {@link io.micronaut.web.router.builder.RouteSpec#annotationMetadata}.
     */
    static final VaadinNettyRoute ELEMENT = new VaadinNettyRoute();

    private VaadinNettyRoute() {
    }

    /**
     * Whether a matched route is one of Vaadin's routes on Netty.
     *
     * @param routeMatch The matched route of a request
     * @return True for a route of {@link VaadinNettyRoutes} or of the push WebSocket endpoint
     */
    public static boolean isVaadinRoute(RouteMatch<?> routeMatch) {
        RouteInfo<?> routeInfo = routeMatch.getRouteInfo();
        if (routeInfo instanceof MethodBasedRouteInfo<?, ?> methodRoute
            && methodRoute.getAnnotationMetadataProvider().orElse(null) == ELEMENT) {
            return true;
        }
        return routeInfo.getDeclaringType() == VaadinPushWebSocket.class;
    }
}
