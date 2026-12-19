package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin mapped under a prefix, below the context path of the server, with exclusions that only apply when Vaadin
 * serves the root.
 */
@MicronautTest
@Property(name = "spec.name", value = "ContextPathTest")
@Property(name = "micronaut.server.context-path", value = "/app")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.url-mapping", value = "/ui/*")
@Property(name = "vaadin.exclude-urls", value = "/**")
class ContextPathTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    VaadinNettyRuntime runtime;

    @Test
    void vaadinServesItsPrefixBelowTheContextPath() {
        String body = client.toBlocking().retrieve("/app/ui/");
        assertTrue(body.contains("Hello from Vaadin"), body);
    }

    @Test
    void theServletSeesTheContextPath() {
        assertEquals("/app", runtime.servletContext().getContextPath());
    }
}
