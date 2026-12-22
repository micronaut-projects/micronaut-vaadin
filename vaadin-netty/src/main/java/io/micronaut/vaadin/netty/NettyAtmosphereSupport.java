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
import org.atmosphere.container.Servlet30CometSupport;
import org.atmosphere.cpr.Action;
import org.atmosphere.cpr.AtmosphereConfig;
import org.atmosphere.cpr.AtmosphereRequest;
import org.atmosphere.cpr.AtmosphereResourceImpl;
import org.atmosphere.cpr.AtmosphereResponse;
import org.atmosphere.cpr.FrameworkConfig;

import jakarta.servlet.ServletException;
import java.io.IOException;

/**
 * The asynchronous support of Atmosphere on Netty: long polling through the asynchronous servlet API of
 * the facade, and WebSockets through Micronaut's WebSocket support, which {@link VaadinPushWebSocket}
 * hands to Atmosphere.
 *
 * <p>Atmosphere creates it by name, from the initialization parameters of the Vaadin servlet.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class NettyAtmosphereSupport extends Servlet30CometSupport {

    private static final String RESUMED = NettyAtmosphereSupport.class.getName() + ".resumed";

    /**
     * @param config The Atmosphere configuration
     */
    public NettyAtmosphereSupport(AtmosphereConfig config) {
        super(config);
    }

    /**
     * Atmosphere completes the asynchronous context of a request when it resumes it, and stores that context as the last
     * step of suspending the request. Something pushed from another thread in between resumes a request that has no
     * context yet, which then waited forever: it completes here instead. Either thread writes what the other one reads
     * before it reads itself, so at least one of them completes the context, and completing it twice does nothing.
     */
    @Override
    public Action service(AtmosphereRequest request, AtmosphereResponse response) throws IOException, ServletException {
        Action action = super.service(request, response);
        if (request.getAttribute(FrameworkConfig.ASYNC_CONTEXT) instanceof NettyAsyncContext asyncContext) {
            asyncContext.longPoll();
        }
        if (request.getAttribute(RESUMED) != null) {
            endAsyncContext(request);
        }
        return action;
    }

    @Override
    public void action(AtmosphereResourceImpl resource) {
        if (resource.action().type() == Action.TYPE.RESUME && resource.isInScope()) {
            resource.getRequest(false).setAttribute(RESUMED, true);
        }
        super.action(resource);
    }

    @Override
    public boolean supportWebSocket() {
        return true;
    }

    @Override
    public String getContainerName() {
        return "Micronaut Netty";
    }
}
