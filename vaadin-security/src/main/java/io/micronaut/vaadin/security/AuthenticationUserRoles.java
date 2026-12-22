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
import io.micronaut.http.HttpRequest;
import io.micronaut.security.authentication.Authentication;
import io.micronaut.vaadin.netty.VaadinUserRoles;
import jakarta.inject.Singleton;

/**
 * The roles of the users of Vaadin's requests on Netty: those of the {@link Authentication} of Micronaut Security, so
 * that {@code VaadinRequest.isUserInRole} agrees with the access control of the views.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
@Requires(classes = VaadinUserRoles.class)
final class AuthenticationUserRoles implements VaadinUserRoles {

    @Override
    public boolean isUserInRole(HttpRequest<?> request, String role) {
        return request.getUserPrincipal(Authentication.class)
            .map(authentication -> authentication.getRoles().contains(role))
            .orElse(false);
    }
}
