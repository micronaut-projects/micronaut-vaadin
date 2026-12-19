package io.micronaut.vaadin.security;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A login view whose route has a parameter: the configured path is kept as a URL, which carries the parameter.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.security.login-view", value = "/tenant/acme/login")
class ParameterizedLoginViewTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void anonymousUsersAreSentToTheLoginUrl() {
        String page = page(HttpRequest.GET("/admin"));
        assertFalse(page.contains("Admin area"), page);
        assertTrue(page.contains("[\"/tenant/acme/login\",\"_self\""), page);
    }

    @Test
    void theLoginUrlShowsTheView() {
        String page = page(HttpRequest.GET("/tenant/acme/login"));
        assertTrue(page.contains("Sign in to acme"), page);
    }

    private String page(HttpRequest<?> request) {
        try {
            return client.toBlocking().retrieve(request);
        } catch (HttpClientResponseException e) {
            return e.getStatus() + " " + e.getResponse().getBody(String.class).orElse("");
        }
    }
}
