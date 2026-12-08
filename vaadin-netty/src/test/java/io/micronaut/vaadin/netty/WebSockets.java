package io.micronaut.vaadin.netty;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Opens WebSockets to the server under test.
 */
final class WebSockets {

    static final int SWITCHING_PROTOCOLS = 101;

    private WebSockets() {
    }

    /**
     * Opens a WebSocket, and reports the status of the handshake: a timeout or a connection failure fails the test, so that
     * it is never mistaken for a declined upgrade.
     *
     * @param uri The URI of the endpoint
     * @return 101 when the server upgraded the connection to a WebSocket, or the status with which it declined
     */
    static int handshake(URI uri) {
        try (HttpClient client = HttpClient.newHttpClient()) {
            WebSocket webSocket = client.newWebSocketBuilder()
                .buildAsync(uri, new WebSocket.Listener() {
                })
                .get(10, TimeUnit.SECONDS);
            webSocket.abort();
            return SWITCHING_PROTOCOLS;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException declined) {
                return declined.getResponse().statusCode();
            }
            throw new AssertionError("The WebSocket handshake with " + uri + " failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while opening a WebSocket to " + uri, e);
        } catch (TimeoutException e) {
            throw new AssertionError("No WebSocket handshake with " + uri, e);
        }
    }
}
