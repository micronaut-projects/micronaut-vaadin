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
 * A login path that is not a route of Vaadin, such as a page served by a controller.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.security.login-view", value = "/sign-in")
class UrlLoginViewTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void anonymousUsersAreSentToTheLoginView() {
        String page = page(HttpRequest.GET("/admin"));
        assertFalse(page.contains("Admin area"), page);
        // the login path is not a route of Vaadin: the browser is sent to the URL
        assertTrue(page.contains("[\"/sign-in\",\"_self\""), page);
        assertFalse(page.contains("Please log in") || page.contains("Staff sign in"), page);
    }

    private String page(HttpRequest<?> request) {
        try {
            return client.toBlocking().retrieve(request);
        } catch (HttpClientResponseException e) {
            return e.getStatus() + " " + e.getResponse().getBody(String.class).orElse("");
        }
    }
}
