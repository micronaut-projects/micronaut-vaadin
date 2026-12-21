package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin mapped to the root of an application served under a context path: the routes of Micronaut
 * include the context path.
 */
@MicronautTest
@Property(name = "micronaut.server.context-path", value = "/app")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "micronaut.router.static-resources.assets.paths", value = "classpath:public")
@Property(name = "micronaut.router.static-resources.assets.mapping", value = "/assets/**")
@Property(name = "vaadin.eager-server-load", value = "true")
class ContextPathTest {

    private final HttpClient client = HttpClient.newHttpClient();

    @Inject
    EmbeddedServer server;

    @Test
    void controllersKeepTheirRoutesUnderTheContextPath() throws Exception {
        HttpResponse<String> response = get("/app/api/hello");
        assertEquals(200, response.statusCode());
        assertEquals("Hello from Micronaut", response.body());
    }

    @Test
    void vaadinServesTheRootOfTheContextPath() throws Exception {
        HttpResponse<String> response = get("/app/");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Hello from Vaadin"), response.body());
    }

    @Test
    void staticResourcesKeepTheirMappingUnderTheContextPath() throws Exception {
        HttpResponse<String> response = get("/app/assets/static.txt");
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("Hello from a static file", response.body().trim());
    }

    private HttpResponse<String> get(String path) throws Exception {
        URI uri = URI.create("http://localhost:" + server.getPort() + path);
        return client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }
}
