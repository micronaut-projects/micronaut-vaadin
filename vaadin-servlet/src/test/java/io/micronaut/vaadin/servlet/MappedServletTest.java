package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.servlet.ServletContainerInitializer;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin mapped to the root of the application next to a servlet that the application maps explicitly: the
 * container's mapping of the servlet wins over the fallback to Vaadin.
 */
@MicronautTest
@Property(name = "spec.name", value = "MappedServletTest")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class MappedServletTest {

    private final HttpClient client = HttpClient.newHttpClient();

    @Inject
    EmbeddedServer server;

    @Test
    void anExplicitlyMappedServletReceivesItsRequests() throws Exception {
        HttpResponse<String> response = get("/reports/monthly");
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("Report /monthly", response.body());
    }

    @Test
    void vaadinStillServesTheRoot() throws Exception {
        HttpResponse<String> response = get("/");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Hello from Vaadin"), response.body());
    }

    private HttpResponse<String> get(String path) throws Exception {
        URI uri = URI.create("http://localhost:" + server.getPort() + path);
        return client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Maps a servlet of the application to {@code /reports/*}.
     */
    @Singleton
    @Requires(property = "spec.name", value = "MappedServletTest")
    static class ReportsServletInitializer implements ServletContainerInitializer {
        @Override
        public void onStartup(Set<Class<?>> classes, ServletContext servletContext) {
            servletContext.addServlet("reportsServlet", new ReportsServlet()).addMapping("/reports/*");
        }
    }

    static class ReportsServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            response.getWriter().write("Report " + request.getPathInfo());
        }
    }
}
