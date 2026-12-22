package io.micronaut.vaadin.netty;

import com.vaadin.flow.component.UI;
import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.instrument.InstrumentedExecutorService;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.IdleView;
import io.micronaut.vaadin.netty.app.TickView;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polls that wait, on a server that closes connections idle for five seconds.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "micronaut.server.idle-timeout", value = "5s")
class LongPollingTest {

    private static final String PUSH = "/VAADIN/push";

    @Inject
    EmbeddedServer server;

    @Inject
    @Named(TaskExecutors.SCHEDULED)
    ExecutorService scheduled;

    @Test
    void aPollWithNothingToPushEndsBeforeItsConnection() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Page page = client.open("/idle");
            UI ui = IdleView.SHOWN.get();
            // the server answers the poll, rather than closing the connection under it
            String ended = client.longPoll(PUSH, page);
            assertFalse(ended.contains("pushed later"), ended);

            // and the next poll receives the next update
            CompletableFuture<String> next = client.longPollAsync(PUSH, page);
            await(() -> isPushConnected(ui));
            ui.access(() -> ui.add("pushed later"));
            String pushed = next.get(10, TimeUnit.SECONDS);
            assertTrue(pushed.contains("pushed later"), pushed);
        }
    }

    @Test
    void closingTheConnectionOfAPollDisconnectsPush() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Page page = client.open("/idle");
            UI ui = IdleView.SHOWN.get();
            client.longPollAsync(PUSH, page);
            await(() -> isPushConnected(ui));
            long closed = System.nanoTime();
            client.close();
            await(() -> !isPushConnected(ui));
            // before the poll would have ended on its own
            assertTrue(Duration.ofNanos(System.nanoTime() - closed).toMillis() < 3000);
        }
    }

    @Test
    void pollsLeaveNoTasksInTheScheduler() throws Exception {
        try (PushClient client = new PushClient(server.getPort())) {
            PushClient.Page page = client.open("/ticks");
            for (int poll = 0; poll < 5; poll++) {
                client.longPoll(PUSH, page);
            }
        }
        ExecutorService executor = scheduled;
        while (executor instanceof InstrumentedExecutorService instrumented) {
            executor = instrumented.getTarget();
        }
        assertEquals(0, ((ScheduledThreadPoolExecutor) executor).getQueue().stream()
            .filter(task -> ((Future<?>) task).isCancelled()).count());
    }

    @Test
    void theLimitIsBelowTheIdleTimeout() {
        assertEquals(Duration.ofMinutes(4), VaadinNettyRuntime.maxAsyncTimeout(Duration.ofMinutes(5)));
        assertNull(VaadinNettyRuntime.maxAsyncTimeout(Duration.ofSeconds(-1)));
        assertNull(VaadinNettyRuntime.maxAsyncTimeout(Duration.ZERO));
        assertNull(VaadinNettyRuntime.maxAsyncTimeout(null));
    }

    private static boolean isPushConnected(UI ui) {
        ui.getSession().lock();
        try {
            return ui.getInternals().getPushConnection().isConnected();
        } finally {
            ui.getSession().unlock();
        }
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "Timed out");
            Thread.sleep(20);
        }
    }
}
