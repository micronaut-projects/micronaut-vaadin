package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.BlockingHttpClient;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin mapped to the root of the application, next to a controller. The production frontend bundle is
 * replaced by a stand-in index.html, and the first view is rendered into it on the server.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.exclude-urls", value = "/excluded/**")
@Property(name = "micronaut.router.static-resources.default.paths", value = "classpath:public")
@Property(name = "micronaut.router.static-resources.default.mapping", value = "/**")
@Property(name = "micronaut.server.cors.enabled", value = "true")
@Property(name = "micronaut.server.cors.configurations.api.allowed-origins", value = "https://example.com")
class RootMappingTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    EmbeddedServer server;

    @Test
    void vaadinRendersTheViewWithItsInjectedService() {
        HttpResponse<String> response = client.toBlocking().exchange(HttpRequest.GET("/"), String.class);
        assertEquals(HttpStatus.OK, response.status());
        assertTrue(response.body().contains("Hello from Vaadin"), response.body());
    }

    @Test
    void vaadinKeepsItsStateInTheHttpSession() throws Exception {
        // a client without cookies, so the session is always new
        java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient().send(
            java.net.http.HttpRequest.newBuilder(server.getURI().resolve("/")).build(),
            java.net.http.HttpResponse.BodyHandlers.ofString());
        assertTrue(response.headers().allValues("Set-Cookie").stream().anyMatch(cookie -> cookie.startsWith("JSESSIONID=")),
            () -> "No session cookie: " + response.headers().map());
    }

    @Test
    void controllersKeepTheirRoutes() {
        assertEquals("Hello from Micronaut", client.toBlocking().retrieve("/api/hello"));
    }

    @Test
    void controllersOfCustomMethodsKeepTheirRoutes() throws Exception {
        java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient().send(
            java.net.http.HttpRequest.newBuilder(server.getURI().resolve("/api/report"))
                .method("REPORT", java.net.http.HttpRequest.BodyPublishers.noBody())
                .build(),
            java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("Report from Micronaut", response.body());
    }

    @Test
    void routesThatTestTheHeadersOfTheRequestKeepTheirRequests() {
        BlockingHttpClient blocking = client.toBlocking();
        assertEquals("Tenant from Micronaut", blocking.retrieve(HttpRequest.GET("/tenant").header("X-Tenant", "acme")));
        // without the header, the route does not match: the request goes to Vaadin
        HttpClientResponseException e = assertThrows(HttpClientResponseException.class, () -> blocking.retrieve("/tenant"));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
        String body = e.getResponse().getBody(String.class).orElse("");
        assertTrue(body.contains("Could not navigate"), body);
    }

    @Test
    void routesThatTestThePathOfTheRequestKeepTheirRequests() {
        assertEquals("Report 42 from Micronaut", client.toBlocking().retrieve("/reports/42"));
    }

    @Test
    void unknownPathsGoToVaadin() {
        BlockingHttpClient blocking = client.toBlocking();
        HttpClientResponseException e = assertThrows(HttpClientResponseException.class, () -> blocking.retrieve("/missing"));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
        String body = e.getResponse().getBody(String.class).orElse("");
        assertTrue(body.contains("Could not navigate"), body);
    }

    @Test
    void excludedPathsStayWithMicronaut() {
        // a view of Vaadin is at the excluded path, so the request would render it if it reached Vaadin
        BlockingHttpClient blocking = client.toBlocking();
        HttpClientResponseException e = assertThrows(HttpClientResponseException.class, () -> blocking.retrieve("/excluded/page"));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatus());
        String body = e.getResponse().getBody(String.class).orElse("");
        assertFalse(body.contains("Excluded view"), body);
    }

    @Test
    void staticResourcesStayWithMicronaut() {
        assertEquals("Hello from a static file", client.toBlocking().retrieve("/static.txt").trim());
    }

    @Test
    void theRootGoesToVaadinRatherThanAStaticIndex() {
        String body = client.toBlocking().retrieve("/");
        assertTrue(body.contains("Hello from Vaadin"), body);
        assertFalse(body.contains("Static index"), body);
    }

    @Test
    void corsPreflightsOfControllersAreAnsweredByMicronaut() throws Exception {
        java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient().send(
            java.net.http.HttpRequest.newBuilder(server.getURI().resolve("/api/hello"))
                .method("OPTIONS", java.net.http.HttpRequest.BodyPublishers.noBody())
                .header("Origin", "https://example.com")
                .header("Access-Control-Request-Method", "GET")
                .build(),
            java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("https://example.com", response.headers().firstValue("Access-Control-Allow-Origin").orElse(null),
            () -> response.headers().map().toString());
    }

    @Test
    void vaadinGetsTheDecodedPathOfTheRequest() {
        assertEquals("Hello from an encoded name",
            client.toBlocking().retrieve("/VAADIN/assets/encoded%20name.txt").trim());
    }
}
