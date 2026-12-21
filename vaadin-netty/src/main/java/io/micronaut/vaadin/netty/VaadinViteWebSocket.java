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

import com.vaadin.base.devserver.ViteHandler;
import com.vaadin.base.devserver.viteproxy.ViteWebsocketConnection;
import com.vaadin.base.devserver.viteproxy.ViteWebsocketEndpoint;
import io.micronaut.context.annotation.Requires;
import io.micronaut.http.MediaType;
import io.micronaut.security.annotation.Secured;
import io.micronaut.websocket.CloseReason;
import io.micronaut.websocket.WebSocketSession;
import io.micronaut.websocket.annotation.OnClose;
import io.micronaut.websocket.annotation.OnError;
import io.micronaut.websocket.annotation.OnMessage;
import io.micronaut.websocket.annotation.OnOpen;
import io.micronaut.websocket.annotation.ServerWebSocket;
import jakarta.inject.Inject;
import jakarta.websocket.server.ServerEndpointConfig;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * The proxy of Vite's WebSocket, through which the browser receives the changes of the frontend sources
 * when Vaadin's development mode runs Vite ({@code vaadin.frontend.hotdeploy}). Vaadin registers its own
 * proxy endpoint with the servlet WebSocket container, which Netty does not have: this endpoint relays each
 * connection to Vite in its place, with Vaadin's own connection to Vite.
 *
 * <p>Its events arrive in order on the event loop and run in that order on the blocking executor, so that
 * connecting to, sending to, or closing Vite never blocks a Netty event loop.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@ServerWebSocket(value = "/VAADIN/", subprotocols = "vite-hmr,vite-ping")
@Secured("isAnonymous()") // Vaadin controls the access to its views
@Requires(classes = ViteWebsocketConnection.class)
final class VaadinViteWebSocket {

    private static final Logger LOG = LoggerFactory.getLogger(VaadinViteWebSocket.class);

    private final Supplier<NettyServerContainer> serverContainer;
    private final Executor executor;
    // by connection: the attributes of a WebSocket session are those of the HTTP session with Micronaut Session
    private final Map<String, ViteConnection> connections = new ConcurrentHashMap<>();

    @Inject
    VaadinViteWebSocket(VaadinNettyRuntime runtime) {
        this(runtime::serverContainer, runtime.executor());
    }

    VaadinViteWebSocket(Supplier<NettyServerContainer> serverContainer, Executor executor) {
        this.serverContainer = serverContainer;
        this.executor = executor;
    }

    @OnOpen
    void open(WebSocketSession session) {
        ServerEndpointConfig endpoint = serverContainer.get().endpoint(ViteWebsocketEndpoint.class);
        if (endpoint == null || !(endpoint.getUserProperties().get(ViteWebsocketEndpoint.VITE_HANDLER) instanceof ViteHandler vite)) {
            // Vite does not run: Vaadin serves its development bundle
            session.close(CloseReason.GOING_AWAY);
            return;
        }
        ViteConnection connection = new ViteConnection(executor);
        connections.put(session.getId(), connection);
        String subprotocol = session.getSubprotocol().orElse(null);
        connection.runInOrder(() -> connection.open(vite, subprotocol, session));
    }

    @OnMessage
    void message(String message, WebSocketSession session) {
        ViteConnection connection = connections.get(session.getId());
        if (connection != null) {
            connection.runInOrder(() -> connection.send(message));
        }
    }

    @OnClose
    void close(WebSocketSession session) {
        closeConnection(session);
    }

    @OnError
    void error(WebSocketSession session, Throwable error) {
        LOG.debug("The WebSocket session to Vite failed", error);
        closeConnection(session);
    }

    int connectionCount() {
        return connections.size();
    }

    private void closeConnection(WebSocketSession session) {
        ViteConnection connection = connections.remove(session.getId());
        if (connection != null) {
            connection.runInOrder(connection::close);
        }
    }

    @FunctionalInterface
    private interface ThrowingTask {
        void run() throws ExecutionException, InterruptedException;
    }

    private static final class ViteConnection {

        private final Executor executor;
        private CompletableFuture<Void> tail = CompletableFuture.completedFuture(null);
        private @Nullable ViteWebsocketConnection delegate;

        ViteConnection(Executor executor) {
            this.executor = executor;
        }

        synchronized void runInOrder(ThrowingTask task) {
            tail = tail.thenRunAsync(() -> {
                try {
                    task.run();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOG.debug("The proxy to Vite was interrupted", e);
                } catch (ExecutionException | RuntimeException e) {
                    LOG.debug("The proxy to Vite failed", e);
                }
            }, executor).exceptionally(failure -> {
                // the executor rejected the task: the later tasks, such as the close of the connection, still run
                LOG.debug("A task of the proxy to Vite could not be scheduled", failure);
                return null;
            });
        }

        void open(ViteHandler vite, @Nullable String subprotocol, WebSocketSession session) {
            delegate = new ViteWebsocketConnection(vite.getPort(), vite.getPathToVaadin(), subprotocol,
                message -> session.sendAsync(message, MediaType.TEXT_PLAIN_TYPE),
                () -> session.close(CloseReason.NORMAL),
                error -> {
                    LOG.debug("The connection to Vite failed", error);
                    session.close(CloseReason.INTERNAL_ERROR);
                });
        }

        void send(String message) throws ExecutionException, InterruptedException {
            if (delegate != null) {
                delegate.send(message);
            }
        }

        void close() throws ExecutionException, InterruptedException {
            if (delegate != null) {
                delegate.close();
            }
        }
    }
}
