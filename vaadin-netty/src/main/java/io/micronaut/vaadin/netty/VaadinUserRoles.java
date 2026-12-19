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

import io.micronaut.core.annotation.Internal;
import io.micronaut.http.HttpRequest;

/**
 * Tells the servlet facade of Netty whether the user of a request has a role: {@code HttpServletRequest.isUserInRole},
 * which Flow's access control asks, is true when one of these beans says so. A servlet container knows the roles of
 * its users itself; on Netty, the module that authenticates the user provides them, as Micronaut Security does with
 * the Vaadin security module.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
@FunctionalInterface
public interface VaadinUserRoles {

    /**
     * Whether the user of a request has a role.
     *
     * @param request The request of an authenticated user
     * @param role    A role
     * @return Whether the user has the role
     */
    boolean isUserInRole(HttpRequest<?> request, String role);
}
