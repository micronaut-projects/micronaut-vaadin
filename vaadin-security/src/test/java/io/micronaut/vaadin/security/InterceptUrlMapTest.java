package io.micronaut.vaadin.security;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A catch-all {@code intercept-url-map} rule protects the controllers of the application, whatever their path,
 * while Vaadin's static resources and push stay reachable.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "micronaut.security.intercept-url-map[0].pattern", value = "/**")
@Property(name = "micronaut.security.intercept-url-map[0].access[0]", value = "isAuthenticated()")
class InterceptUrlMapTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void controllersBelowTheStaticResourcesOfVaadinFollowTheInterceptUrlMap() {
        assertEquals(HttpStatus.UNAUTHORIZED, exchange(HttpRequest.GET("/VAADIN/static/reports/daily")).getStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange(HttpRequest.HEAD("/VAADIN/static/reports/daily")).getStatus());
        HttpResponse<String> authenticated = exchange(HttpRequest.GET("/VAADIN/static/reports/daily").basicAuth("user", "secret"));
        assertEquals(HttpStatus.OK, authenticated.getStatus());
        assertEquals("daily report", authenticated.body());
    }

    @Test
    void staticResourcesOfVaadinStayReachable() {
        HttpResponse<String> response = exchange(HttpRequest.GET("/VAADIN/static/push/vaadinPush.js"));
        assertEquals(HttpStatus.OK, response.getStatus());
        assertTrue(response.body() != null && !response.body().isEmpty());
    }

    @Test
    void pushOfVaadinStaysReachable() {
        HttpResponse<String> response = exchange(HttpRequest.GET(
            "/VAADIN/push?v-r=push&v-uiId=0&v-pushId=probe&X-Atmosphere-Transport=long-polling&X-Atmosphere-tracking-id=0"));
        // the push handler of Vaadin answered: a push request without a UI is told its session expired, by Atmosphere
        assertEquals(HttpStatus.OK, response.getStatus(), response::body);
        assertTrue(response.getHeaders().contains("X-Atmosphere-tracking-id"), () -> response.getHeaders().asMap().toString());
        assertEquals("{\"meta\":{\"async\":true,\"sessionExpired\":true}}", String.valueOf(response.body()).strip());
    }

    private HttpResponse<String> exchange(HttpRequest<?> request) {
        try {
            return client.toBlocking().exchange(request, String.class);
        } catch (HttpClientResponseException e) {
            return HttpResponse.<String>status(e.getStatus()).body(e.getResponse().getBody(String.class).orElse(""));
        }
    }
}
