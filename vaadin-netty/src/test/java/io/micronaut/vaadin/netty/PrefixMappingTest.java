package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.BlockingHttpClient;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin mapped under a prefix: the rest of the application belongs to Micronaut.
 */
@MicronautTest
@Property(name = "spec.name", value = "PrefixMappingTest")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.url-mapping", value = "/ui/*")
class PrefixMappingTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    EmbeddedServer server;

    @Test
    void vaadinServesItsPrefix() {
        String body = client.toBlocking().retrieve("/ui/");
        assertTrue(body.contains("Hello from Vaadin"), body);
    }

    @Test
    void aRouteOfTheApplicationBelowThePrefixWins() {
        assertEquals("Served by a controller", client.toBlocking().retrieve("/ui/status"));
        String body = client.toBlocking().retrieve("/ui/");
        assertTrue(body.contains("Hello from Vaadin"), body);
    }

    @Test
    void theRestBelongsToMicronaut() {
        assertEquals("Hello from Micronaut", client.toBlocking().retrieve("/api/hello"));
        BlockingHttpClient blocking = client.toBlocking();
        HttpClientResponseException e = assertThrows(HttpClientResponseException.class, () -> blocking.retrieve("/missing"));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
    }

    @Test
    void pushOpensAWebSocketAtThePrefixPath() {
        assertEquals(WebSockets.SWITCHING_PROTOCOLS, WebSockets.handshake(URI.create("ws://localhost:" + server.getPort() + "/ui/VAADIN/push?v-r=push&v-uiId=0&v-pushId=none")));
    }
}
