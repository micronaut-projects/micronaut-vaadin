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
 * A login view registered with the route prefix of its layout.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.security.login-view", value = "/staff/login")
class PrefixedLoginViewTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void anonymousUsersAreSentToTheLoginView() {
        String page = page(HttpRequest.GET("/admin"));
        assertFalse(page.contains("Admin area"), page);
        // the login path is the route of a view below a layout with a route prefix: Vaadin navigates to it
        assertTrue(page.contains("Staff sign in"), page);
        assertFalse(page.contains("Please log in"), page);
    }

    private String page(HttpRequest<?> request) {
        try {
            return client.toBlocking().retrieve(request);
        } catch (HttpClientResponseException e) {
            return e.getStatus() + " " + e.getResponse().getBody(String.class).orElse("");
        }
    }
}
