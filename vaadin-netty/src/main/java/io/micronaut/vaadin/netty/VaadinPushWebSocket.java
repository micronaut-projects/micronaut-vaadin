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

import io.micronaut.http.HttpRequest;
import io.micronaut.http.annotation.RouteCondition;
import io.micronaut.security.annotation.Secured;
import io.micronaut.websocket.CloseReason;
import io.micronaut.websocket.WebSocketSession;
import io.micronaut.websocket.annotation.OnClose;
import io.micronaut.websocket.annotation.OnError;
import io.micronaut.websocket.annotation.OnMessage;
import io.micronaut.websocket.annotation.OnOpen;
import io.micronaut.websocket.annotation.ServerWebSocket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The WebSocket endpoint of Vaadin's push on Netty, at {@code /VAADIN/push} when Vaadin serves the root, and under
 * the prefix of its mapping otherwise, such as {@code /ui/VAADIN/push} for {@code /ui/*}. Its events arrive in order on the event loop, and
 * {@link AtmosphereWebSocket} runs them in that order on the blocking executor: Vaadin locks the session
 * of the user while it handles a message.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
// the template matches the push path below any prefix, and the condition only the one of the configured mapping:
// the upgrade of any other path finds no route
@ServerWebSocket("/{+prefix:.*}VAADIN/push")
@Secured("isAnonymous()") // Vaadin controls the access to its views
final class VaadinPushWebSocket {

    // the push path of the configured mapping: Micronaut routes only WebSocket upgrades to the endpoint, so the long
    // polling of push, a plain GET of the same path, goes to Vaadin's route
    private static final String PUSH_PATH = "#{ctx[io.micronaut.vaadin.netty.VaadinNettyRuntime].isPushPath(request.path)}";
    private static final Logger LOG = LoggerFactory.getLogger(VaadinPushWebSocket.class);

    private final VaadinNettyRuntime runtime;

    VaadinPushWebSocket(VaadinNettyRuntime runtime) {
        this.runtime = runtime;
    }

    @RouteCondition(PUSH_PATH)
    @OnOpen
    void open(WebSocketSession session, HttpRequest<?> upgradeRequest) {
        runtime.openPush(session, upgradeRequest);
    }

    @RouteCondition(PUSH_PATH)
    @OnMessage
    void message(String message, WebSocketSession session) {
        runtime.pushMessage(session, message);
    }

    @OnClose
    void close(WebSocketSession session, CloseReason reason) {
        runtime.closePush(session, reason.getCode());
    }

    @OnError
    void error(WebSocketSession session, Throwable error) {
        LOG.debug("Vaadin push WebSocket failed", error);
        runtime.closePush(session, CloseReason.ABNORMAL_CLOSURE.getCode());
    }
}
