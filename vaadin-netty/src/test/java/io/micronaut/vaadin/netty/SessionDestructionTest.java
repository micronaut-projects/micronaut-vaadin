package io.micronaut.vaadin.netty;

import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinSessionState;
import io.micronaut.context.BeanContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.SessionCounter;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When Micronaut Session deletes or expires a session, the Vaadin session bound to it is destroyed.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class SessionDestructionTest {

    @Inject
    EmbeddedServer server;

    @Inject
    SessionStore<Session> sessionStore;

    @Inject
    BeanContext beanContext;

    @Test
    void theVaadinSessionIsClosedWhenTheStoreDeletesItsSession() throws Exception {
        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(HttpRequest.newBuilder(server.getURI().resolve("/")).build(), HttpResponse.BodyHandlers.ofString());
        }
        String id = response.headers().allValues("Set-Cookie").stream()
            .filter(cookie -> cookie.startsWith("SESSION="))
            .map(cookie -> cookie.substring("SESSION=".length(), cookie.indexOf(';')))
            // Micronaut Session encodes the ID in its cookie
            .map(value -> new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8))
            .findFirst()
            .orElseThrow();
        Session session = sessionStore.findSession(id).get().orElseThrow();
        VaadinSession vaadinSession = session.names().stream()
            .map(name -> session.get(name).orElse(null))
            .filter(VaadinSession.class::isInstance)
            .map(VaadinSession.class::cast)
            .findFirst()
            .orElseThrow();
        assertEquals(VaadinSessionState.OPEN, state(vaadinSession));
        SessionCounter.DESTROYED.set(0);
        vaadinSession.accessSynchronously(() -> beanContext.getBean(SessionCounter.class));

        sessionStore.deleteSession(id).get();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (state(vaadinSession) != VaadinSessionState.CLOSED && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertEquals(VaadinSessionState.CLOSED, state(vaadinSession));
        // the session-scoped bean is destroyed once
        Thread.sleep(200);
        assertEquals(1, SessionCounter.DESTROYED.get());
    }

    private static VaadinSessionState state(VaadinSession session) {
        session.getLockInstance().lock();
        try {
            return session.getState();
        } finally {
            session.getLockInstance().unlock();
        }
    }
}
