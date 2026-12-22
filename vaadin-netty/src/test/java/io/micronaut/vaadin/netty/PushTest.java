package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.TickView;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Push on Netty, with Vaadin at the root: a view updated from a background thread reaches the client of its
 * UI over a WebSocket of Micronaut, or over long polling.
 */
@TestMethodOrder(MethodOrderer.Random.class)
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class PushTest {

    private static final String PUSH = "/VAADIN/push";

    @Inject
    EmbeddedServer server;

    @Test
    void updatesArePushedOverTheWebSocket() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Messages messages = client.webSocket(PUSH, client.open("/ticks"));
            assertTrue(messages.awaitMessageContaining(TickView.TICK));
        }
    }

    @Test
    void closingOneTabLeavesPushWorkingInTheOther() throws Exception {
        // two tabs of the same browser: two UIs in one HTTP session, each with its WebSocket
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Messages first = client.webSocket(PUSH, client.open("/ticks"));
            PushClient.Messages second = client.webSocket(PUSH, client.open("/ticks"));
            assertTrue(first.awaitMessageContaining(TickView.TICK));
            assertTrue(second.awaitMessageContaining(TickView.TICK));

            first.close();
            second.clear();
            assertTrue(second.awaitMessageContaining(TickView.TICK), "Push stopped in the other tab");
        }
    }

    // a poll races with the updates: what one attempt misses, another one meets
    @RepeatedTest(5)
    void updatesArePushedOverLongPolling() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Page page = client.open("/ticks");
            // the poll waits, in a suspended response, until there is something to push
            String pushed = client.longPoll(PUSH, page);
            for (int poll = 0; poll < 10 && !pushed.contains(TickView.TICK); poll++) {
                pushed = client.longPoll(PUSH, page);
            }
            assertTrue(pushed.contains(TickView.TICK), pushed);
        }
    }

    @Test
    void otherPathsAreNotPushEndpoints() {
        assertEquals(404, WebSockets.handshake(URI.create("ws://localhost:" + server.getPort() + "/other/VAADIN/push")));
        assertEquals(404, WebSockets.handshake(URI.create("ws://localhost:" + server.getPort() + "/apps/ui/VAADIN/push")));
    }
}
