package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Under a context path, Vaadin at the root leaves the static resources, mapped below the context path, to Micronaut.
 */
@MicronautTest
@Property(name = "spec.name", value = "RootContextPathTest")
@Property(name = "micronaut.server.context-path", value = "/app")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "micronaut.router.static-resources.assets.paths", value = "classpath:assets")
@Property(name = "micronaut.router.static-resources.assets.mapping", value = "/assets/**")
class RootContextPathTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void aStaticResourceBelowTheContextPathIsServedByMicronaut() {
        String body = client.toBlocking().retrieve("/app/assets/logo.svg");
        assertTrue(body.contains("<svg"), body);
    }

    @Test
    void vaadinServesTheRootBelowTheContextPath() {
        String body = client.toBlocking().retrieve("/app/");
        assertTrue(body.contains("Hello from Vaadin"), body);
    }
}
