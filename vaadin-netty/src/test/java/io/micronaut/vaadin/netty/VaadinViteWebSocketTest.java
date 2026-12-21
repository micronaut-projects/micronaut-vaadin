package io.micronaut.vaadin.netty;

import com.vaadin.base.devserver.ViteHandler;
import com.vaadin.base.devserver.viteproxy.ViteWebsocketEndpoint;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.startup.ApplicationConfiguration;
import io.micronaut.websocket.CloseReason;
import io.micronaut.websocket.WebSocketSession;
import jakarta.websocket.server.ServerEndpointConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The proxy of Vite's WebSocket runs its blocking work off the caller thread and cleans up on close and error.
 */
class VaadinViteWebSocketTest {

    @TempDir
    Path tempDir;

    @Test
    void closesWithGoingAwayWhenViteIsNotRunning() {
        NettyServerContainer container = new NettyServerContainer();
        VaadinViteWebSocket socket = new VaadinViteWebSocket(() -> container, Runnable::run);
        AtomicReference<@Nullable CloseReason> closedWith = new AtomicReference<>();
        WebSocketSession session = session("s1", closedWith);

        socket.open(session);

        assertEquals(CloseReason.GOING_AWAY, closedWith.get());
        assertEquals(0, socket.connectionCount());
    }

    @Test
    void offloadsConnectionWorkToExecutorAndCleansUpOnError() throws Exception {
        NettyServerContainer container = containerWithVite();

        CountDownLatch executed = new CountDownLatch(1);
        AtomicReference<Thread> workerThread = new AtomicReference<>();
        Executor executor = task -> {
            Thread thread = new Thread(() -> {
                workerThread.set(Thread.currentThread());
                try {
                    task.run();
                } finally {
                    executed.countDown();
                }
            }, "test-blocking");
            thread.start();
        };

        VaadinViteWebSocket socket = new VaadinViteWebSocket(() -> container, executor);
        WebSocketSession session = session("s2", new AtomicReference<>());

        socket.open(session);
        assertEquals(1, socket.connectionCount());
        assertTrue(executed.await(5, TimeUnit.SECONDS));
        assertNotSame(Thread.currentThread(), workerThread.get());

        socket.error(session, new IllegalStateException("boom"));
        assertEquals(0, socket.connectionCount());
    }

    @Test
    void cleansUpOnClose() {
        NettyServerContainer container = containerWithVite();
        VaadinViteWebSocket socket = new VaadinViteWebSocket(() -> container, Runnable::run);
        WebSocketSession session = session("s3", new AtomicReference<>());

        socket.open(session);
        assertEquals(1, socket.connectionCount());
        socket.close(session);
        assertEquals(0, socket.connectionCount());
    }

    @Test
    void closesTheConnectionAfterTheExecutorRejectedASend() {
        NettyServerContainer container = containerWithVite();
        AtomicInteger scheduled = new AtomicInteger();
        Executor executor = task -> {
            if (scheduled.incrementAndGet() == 2) {
                throw new RejectedExecutionException("saturated");
            }
            task.run();
        };
        VaadinViteWebSocket socket = new VaadinViteWebSocket(() -> container, executor);
        WebSocketSession session = session("s4", new AtomicReference<>());

        socket.open(session);
        socket.message("rejected", session);
        socket.close(session);

        // the open, the rejected send, and the close that the rejection does not skip
        assertEquals(3, scheduled.get());
        assertEquals(0, socket.connectionCount());
    }

    private NettyServerContainer containerWithVite() {
        NettyServerContainer container = new NettyServerContainer();
        ServerEndpointConfig config = ServerEndpointConfig.Builder
            .create(ViteWebsocketEndpoint.class, "/VAADIN/")
            .configurator(new ServerEndpointConfig.Configurator() {
            })
            .build();
        config.getUserProperties().put(ViteWebsocketEndpoint.VITE_HANDLER, viteHandler());
        container.addEndpoint(config);
        return container;
    }

    private ViteHandler viteHandler() {
        ApplicationConfiguration configuration = (ApplicationConfiguration) Proxy.newProxyInstance(
            ApplicationConfiguration.class.getClassLoader(),
            new Class<?>[] {ApplicationConfiguration.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getBuildFolder" -> "build";
                case "getStringProperty" -> args != null && args.length > 1 ? args[1] : null;
                case "getBooleanProperty" -> args != null && args.length > 1 ? args[1] : false;
                case "isProductionMode", "reuseDevServer", "isDevMode", "enableDevServer", "isReactEnabled", "isBrotli", "isPnpmEnabled", "isGlobalPnpm", "isBunEnabled", "isDevModeLiveReloadEnabled", "isDevToolsEnabled", "isDevModeOptimizeBundle", "isCloseIdleSessions", "isXsrfProtectionEnabled", "isSendUrlsAsParameters", "isSyncIdCheckEnabled", "isRequestTiming", "isFrontendHotdeploy", "isSerializeSession" -> false;
                default -> null;
            }
        );
        Lookup lookup = (Lookup) Proxy.newProxyInstance(
            Lookup.class.getClassLoader(),
            new Class<?>[] {Lookup.class},
            (proxy, method, args) -> "lookup".equals(method.getName()) && args[0] == ApplicationConfiguration.class ? configuration : null
        );
        return new ViteHandler(lookup, 1, tempDir.toFile(), new CompletableFuture<>());
    }

    private static WebSocketSession session(String id, AtomicReference<@Nullable CloseReason> closedWith) {
        return (WebSocketSession) Proxy.newProxyInstance(
            WebSocketSession.class.getClassLoader(),
            new Class<?>[] {WebSocketSession.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getId" -> id;
                case "getSubprotocol" -> Optional.of("vite-hmr");
                case "close" -> {
                    closedWith.set(args != null && args.length == 1 ? (CloseReason) args[0] : CloseReason.NORMAL);
                    yield null;
                }
                case "sendAsync" -> CompletableFuture.completedFuture(args[0]);
                case "isOpen", "isWritable" -> true;
                case "isSecure" -> false;
                default -> null;
            }
        );
    }
}
