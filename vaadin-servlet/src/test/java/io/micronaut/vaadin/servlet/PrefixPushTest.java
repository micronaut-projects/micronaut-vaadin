package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/**
 * Under a prefix, the push endpoint of Vaadin is below the prefix as well.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.url-mapping", value = "/ui/*")
class PrefixPushTest {

    @Inject
    EmbeddedServer server;

    @Test
    void updatesArePushedBelowThePrefix() throws Exception {
        PushTest.assertPushed(server, "/ui/auto-push", "/ui/VAADIN/push");
    }
}
