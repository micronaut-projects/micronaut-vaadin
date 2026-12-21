package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.TickView;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Push under a prefix of several segments: the push endpoint is the one of the mapping, and no other.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.url-mapping", value = "/apps/ui/*")
class NestedPrefixPushTest {

    @Inject
    EmbeddedServer server;

    @Test
    void updatesArePushedBelowTheNestedPrefix() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Messages messages = client.webSocket("/apps/ui/VAADIN/push", client.open("/apps/ui/ticks"));
            assertTrue(messages.awaitMessageContaining(TickView.TICK));
        }
    }

    @Test
    void otherPrefixesDeclineTheUpgrade() {
        for (String path : new String[] {"/VAADIN/push", "/ui/VAADIN/push", "/other/VAADIN/push", "/apps/VAADIN/push"}) {
            assertEquals(404, WebSockets.handshake(URI.create("ws://localhost:" + server.getPort() + path)), path);
        }
    }
}
