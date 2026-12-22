package io.micronaut.vaadin.netty;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A client of Vaadin's push, like the one of the browser: it opens a page in a session, then connects to the
 * push endpoint of its UI.
 */
final class PushClient implements AutoCloseable {

    private static final Pattern UI_ID = Pattern.compile("\"v-uiId\":(\\d+)");
    private static final Pattern PUSH_ID = Pattern.compile("\"Vaadin-Push-ID\":\"([^\"]+)\"");

    // the cookies, and so the session, are shared by the pages this client opens, as by the tabs of a browser
    private final HttpClient client;
    private final String base;

    PushClient(int port) {
        this(port, HttpClient.Version.HTTP_1_1);
    }

    PushClient(int port, HttpClient.Version version) {
        this.client = HttpClient.newBuilder().version(version).cookieHandler(new CookieManager()).build();
        this.base = "localhost:" + port;
    }

    /**
     * Opens a page.
     *
     * @param path The path of the page
     * @return The page
     */
    Page open(String path) throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create("http://" + base + path)).build(),
            HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response::body);
        return new Page(find(UI_ID, response.body()), find(PUSH_ID, response.body()));
    }

    /**
     * Connects to the push endpoint of a page over a WebSocket.
     *
     * @param pushPath The path of the push endpoint
     * @param page     The page
     * @return The messages pushed to the page
     */
    Messages webSocket(String pushPath, Page page) throws Exception {
        Messages messages = new Messages();
        URI uri = URI.create("ws://" + base + pushPath + "?v-r=push&v-uiId=" + page.uiId() + "&v-pushId=" + page.pushId()
            + "&X-Atmosphere-Transport=websocket&X-Atmosphere-tracking-id=0");
        messages.webSocket = client.newWebSocketBuilder().buildAsync(uri, messages).get(30, TimeUnit.SECONDS);
        return messages;
    }

    /**
     * Polls the push endpoint of a page once, over long polling.
     *
     * @param pushPath The path of the push endpoint
     * @param page     The page
     * @return The body of the response, once the server answered the poll
     */
    String longPoll(String pushPath, Page page) throws Exception {
        return longPollAsync(pushPath, page).get(30, TimeUnit.SECONDS);
    }

    /**
     * Polls the push endpoint of a page once, over long polling, without waiting for the answer.
     *
     * @param pushPath The path of the push endpoint
     * @param page     The page
     * @return The body of the response, once the server answered the poll. Cancelling it closes the connection of the poll,
     * or resets its stream with HTTP/2
     */
    CompletableFuture<String> longPollAsync(String pushPath, Page page) {
        URI uri = URI.create("http://" + base + pushPath + "?v-r=push&v-uiId=" + page.uiId() + "&v-pushId=" + page.pushId()
            + "&X-Atmosphere-Transport=long-polling&X-Atmosphere-tracking-id=0");
        return client.sendAsync(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            assertEquals(200, response.statusCode(), response::body);
            assertEquals(client.version(), response.version());
            return response.body();
        });
    }

    @Override
    public void close() {
        // without waiting for the WebSockets that are still open
        client.shutdownNow();
    }

    private static String find(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertTrue(matcher.find(), () -> "No " + pattern + " in " + body);
        return matcher.group(1);
    }

    /**
     * A page: its UI and the identifier of its push connection.
     *
     * @param uiId   The UI
     * @param pushId The identifier of its push connection
     */
    record Page(String uiId, String pushId) {
    }

    /**
     * The messages pushed over a WebSocket.
     */
    static final class Messages implements WebSocket.Listener {

        private final LinkedBlockingQueue<String> received = new LinkedBlockingQueue<>();
        private final StringBuilder partial = new StringBuilder();
        private WebSocket webSocket;

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                received.add(partial.toString());
                partial.setLength(0);
            }
            socket.request(1);
            return null;
        }

        /**
         * Waits for a message containing a text.
         *
         * @param text The text
         * @return Whether such a message arrived in time
         */
        boolean awaitMessageContaining(String text) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < deadline) {
                String message = received.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (message != null && message.contains(text)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Forgets the messages received so far.
         */
        void clear() {
            received.clear();
        }

        /**
         * Closes the WebSocket, as when its tab closes.
         */
        void close() throws Exception {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(10, TimeUnit.SECONDS);
        }
    }
}
