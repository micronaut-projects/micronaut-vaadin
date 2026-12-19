package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.servlet.app.AutoPushView;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Push runs over a JSR-356 WebSocket endpoint that Atmosphere registers with the container: a view
 * updated from a background thread reaches the client over the WebSocket of its UI.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class PushTest {

    private static final Pattern UI_ID = Pattern.compile("\"v-uiId\":(\\d+)");
    private static final Pattern PUSH_ID = Pattern.compile("\"Vaadin-Push-ID\":\"([^\"]+)\"");

    @Inject
    EmbeddedServer server;

    @Test
    void updatesFromBackgroundThreadsArePushedOverTheWebSocket() throws Exception {
        assertPushed(server, "/auto-push", "/VAADIN/push");
    }

    /**
     * Opens a view that updates itself from a background thread, and receives the update over the WebSocket of its UI.
     *
     * @param server   The server
     * @param view     The path of the view
     * @param pushPath The path of the push endpoint
     * @throws Exception If the update does not arrive
     */
    static void assertPushed(EmbeddedServer server, String view, String pushPath) throws Exception {
        // the session of the page carries the UI that the WebSocket connects to
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        HttpResponse<String> page = client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + server.getPort() + view)).build(),
            HttpResponse.BodyHandlers.ofString());
        assertEquals(200, page.statusCode());
        String uiId = find(UI_ID, page.body());
        String pushId = find(PUSH_ID, page.body());

        CompletableFuture<String> pushed = new CompletableFuture<>();
        URI uri = URI.create("ws://localhost:" + server.getPort() + pushPath + "?v-r=push&v-uiId=" + uiId
            + "&v-pushId=" + pushId + "&X-Atmosphere-Transport=websocket&X-Atmosphere-tracking-id=0");
        WebSocket webSocket = client.newWebSocketBuilder()
            .buildAsync(uri, new WebSocket.Listener() {
                private final StringBuilder messages = new StringBuilder();

                @Override
                public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                    messages.append(data);
                    if (messages.indexOf(AutoPushView.PUSHED) >= 0) {
                        pushed.complete(messages.toString());
                    }
                    webSocket.request(1);
                    return null;
                }

                @Override
                public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                    pushed.completeExceptionally(new IllegalStateException("Closed with " + statusCode + ": " + reason + "\n" + messages));
                    return null;
                }
            })
            .get(30, TimeUnit.SECONDS);
        try {
            assertTrue(pushed.get(30, TimeUnit.SECONDS).contains(AutoPushView.PUSHED));
        } finally {
            webSocket.abort();
        }
    }

    private static String find(Pattern pattern, String page) {
        Matcher matcher = pattern.matcher(page);
        assertTrue(matcher.find(), () -> "No " + pattern + " in " + page);
        return matcher.group(1);
    }
}
