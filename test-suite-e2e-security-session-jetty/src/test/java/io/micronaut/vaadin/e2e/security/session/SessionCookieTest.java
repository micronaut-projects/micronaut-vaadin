package io.micronaut.vaadin.e2e.security.session;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Micronaut session of a Vaadin request on Jetty, which does not pass through Micronaut Session's filter.
 */
@MicronautTest
@Property(name = "micronaut.session.http.cookie-max-age", value = "1h")
class SessionCookieTest {

    @Inject
    EmbeddedServer server;

    @Test
    void renewsTheSessionCookieOfAVaadinRequest() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> login = client.send(HttpRequest.newBuilder(uri("/login"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("username=admin&password=secret"))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
            String cookie = sessionCookie(login.headers().allValues("Set-Cookie"));

            HttpResponse<String> view = client.send(HttpRequest.newBuilder(uri("/admin"))
                    .header("Cookie", cookie.substring(0, cookie.indexOf(';')))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
            assertEquals(200, view.statusCode());
            String renewed = sessionCookie(view.headers().allValues("Set-Cookie"));
            assertTrue(renewed.contains("Max-Age=3600"), "the renewed session cookie has no Max-Age=3600");
            assertTrue(renewed.contains("HTTPOnly") || renewed.contains("HttpOnly"), "the renewed session cookie is not HttpOnly");
        }
    }

    @Test
    void rejectsAMalformedSessionCookie() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> view = client.send(HttpRequest.newBuilder(uri("/admin"))
                    .header("Cookie", "SESSION=not*base64")
                    .build(),
                HttpResponse.BodyHandlers.ofString());
            assertEquals(400, view.statusCode());
        }
    }

    private static String sessionCookie(List<String> cookies) {
        return cookies.stream()
            .filter(cookie -> cookie.startsWith("SESSION="))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no SESSION cookie among the " + cookies.size() + " cookies of the response"));
    }

    private URI uri(String path) {
        return server.getURI().resolve(path);
    }
}
