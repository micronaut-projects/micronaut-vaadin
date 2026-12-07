package io.micronaut.vaadin.netty;

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The push WebSocket only takes upgrades: the long polling of push, a plain request of the same path, goes to Vaadin.
 */
class VaadinPushWebSocketTest {

    @Test
    void anUpgradeIsForTheWebSocket() {
        assertTrue(VaadinPushWebSocket.isUpgrade(HttpRequest.GET("/VAADIN/push").header(HttpHeaders.UPGRADE, "websocket")));
    }

    @Test
    void aPlainRequestIsNot() {
        assertFalse(VaadinPushWebSocket.isUpgrade(HttpRequest.GET("/VAADIN/push")));
    }
}
