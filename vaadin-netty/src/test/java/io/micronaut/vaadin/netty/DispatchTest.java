package io.micronaut.vaadin.netty;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The dispatch of a request to the blocking executor, once its uploaded parts are written.
 */
class DispatchTest {

    @Test
    void aRejectedTaskReleasesWhatItHolds() {
        AtomicInteger released = new AtomicInteger();
        AtomicInteger ran = new AtomicInteger();
        CompletableFuture<String> result = VaadinNettyRuntime.dispatch(task -> {
            throw new RejectedExecutionException("full");
        }, () -> {
            ran.incrementAndGet();
            return CompletableFuture.completedFuture("served");
        }, released::incrementAndGet).toCompletableFuture();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, failure.getCause());
        assertEquals(0, ran.get());
        assertEquals(1, released.get());
    }

    @Test
    void aTaskThatRunsReleasesItself() throws Exception {
        AtomicInteger released = new AtomicInteger();
        String result = VaadinNettyRuntime.dispatch(Runnable::run,
            () -> CompletableFuture.completedFuture("served"),
            released::incrementAndGet).toCompletableFuture().get(5, TimeUnit.SECONDS);

        assertEquals("served", result);
        assertEquals(0, released.get());
    }

    @Test
    void aTaskThatFailsFailsTheResult() {
        AtomicInteger released = new AtomicInteger();
        CompletableFuture<String> result = VaadinNettyRuntime.<String>dispatch(Runnable::run, () -> {
            throw new IllegalStateException("broken");
        }, released::incrementAndGet).toCompletableFuture();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals(0, released.get());
    }

    @Test
    void anErrorOfATaskOnAnotherThreadFailsTheResult() throws Exception {
        AtomicInteger released = new AtomicInteger();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CompletableFuture<String> result = VaadinNettyRuntime.<String>dispatch(executor, () -> {
                throw new AssertionError("broken");
            }, released::incrementAndGet).toCompletableFuture();

            ExecutionException failure = assertThrows(ExecutionException.class, () -> result.get(5, TimeUnit.SECONDS));
            assertInstanceOf(AssertionError.class, failure.getCause());
            assertEquals(0, released.get());
        } finally {
            executor.shutdownNow();
        }
    }
}
