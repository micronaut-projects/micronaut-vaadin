package io.micronaut.vaadin.netty;

import com.vaadin.flow.component.UI;
import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.IdleView;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polls that share a connection, as they do with HTTP/2.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "micronaut.server.http-version", value = "2.0")
class Http2LongPollingTest {

    private static final String PUSH = "/VAADIN/push";

    @Inject
    EmbeddedServer server;

    @Test
    void cancellingAPollDisconnectsItsPushAndNoOther() throws Exception {
        try (PushClient client = new PushClient(server.getPort(), HttpClient.Version.HTTP_2)) {
            PushClient.Page cancelledPage = client.open("/idle");
            UI cancelledUi = IdleView.SHOWN.get();
            PushClient.Page otherPage = client.open("/idle");
            UI otherUi = IdleView.SHOWN.get();
            CompletableFuture<String> cancelled = client.longPollAsync(PUSH, cancelledPage);
            CompletableFuture<String> other = client.longPollAsync(PUSH, otherPage);
            LongPollingTest.await(() -> LongPollingTest.isPushConnected(cancelledUi) && LongPollingTest.isPushConnected(otherUi));

            assertTrue(cancelled.cancel(true));
            LongPollingTest.await(() -> !LongPollingTest.isPushConnected(cancelledUi));

            assertFalse(other.isDone());
            otherUi.access(() -> otherUi.add("pushed to the other"));
            String pushed = other.get(10, TimeUnit.SECONDS);
            assertTrue(pushed.contains("pushed to the other"), pushed);
        }
    }
}
