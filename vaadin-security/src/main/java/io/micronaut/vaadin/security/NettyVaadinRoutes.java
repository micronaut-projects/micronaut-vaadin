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
import io.micronaut.vaadin.netty.VaadinNettyRoute;
import io.micronaut.web.router.RouteMatch;
import jakarta.inject.Singleton;

/**
 * The routes of Vaadin on Netty, when the Netty runtime of Vaadin is present.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
@Requires(classes = VaadinNettyRoute.class)
final class NettyVaadinRoutes implements VaadinRoutes {

    @Override
    public boolean isVaadinRoute(RouteMatch<?> routeMatch) {
        return VaadinNettyRoute.isVaadinRoute(routeMatch);
    }
}
