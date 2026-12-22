package io.micronaut.vaadin.netty;

import io.micronaut.http.HttpRequest;
import io.micronaut.scheduling.ScheduledExecutorTaskScheduler;
import io.micronaut.vaadin.MicronautVaadinServlet;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Delayed;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The asynchronous context of a request, used by push over long polling.
 */
class NettyAsyncContextTest {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private final NettyServletContext servletContext = new NettyServletContext(
        getClass().getClassLoader(), new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
    private final NettyHttpServletRequest request = new NettyHttpServletRequest(HttpRequest.GET("/push"),
        new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
    private final NettyHttpServletResponse response = new NettyHttpServletResponse();
    private final List<String> events = new CopyOnWriteArrayList<>();

    @AfterEach
    void shutdown() {
        executor.shutdownNow();
    }

    private NettyAsyncContext asyncContext() {
        request.setAsyncContextFactory(() -> new NettyAsyncContext(request, response, new ScheduledExecutorTaskScheduler(executor), executor, null));
        return (NettyAsyncContext) request.startAsync();
    }

    @Test
    void aRequestIsOnlyAsynchronousWhenTheRuntimeSupportsIt() {
        assertFalse(request.isAsyncSupported());
        assertFalse(request.isAsyncStarted());
        assertThrows(IllegalStateException.class, request::startAsync);
        assertThrows(IllegalStateException.class, request::getAsyncContext);

        NettyAsyncContext asyncContext = asyncContext();
        assertTrue(request.isAsyncSupported());
        assertTrue(request.isAsyncStarted());
        assertSame(asyncContext, request.getAsyncContext());
        assertSame(asyncContext, request.asyncContext());
        assertSame(request, asyncContext.getRequest());
        assertSame(response, asyncContext.getResponse());
        assertTrue(asyncContext.hasOriginalRequestAndResponse());
    }

    @Test
    void theRequestAndResponseGivenToStartAsyncAreKept() {
        NettyHttpServletRequest fresh = freshRequest();
        HttpServletResponseWrapper wrapped = new HttpServletResponseWrapper(response);
        NettyAsyncContext asyncContext = (NettyAsyncContext) fresh.startAsync(fresh, wrapped);
        assertSame(fresh, asyncContext.getRequest());
        assertSame(wrapped, asyncContext.getResponse());
        assertFalse(asyncContext.hasOriginalRequestAndResponse());
    }

    @Test
    void aRequestStartsAsynchronousOnce() {
        // each overload, on a fresh request: the second start in the same dispatch fails, whichever overload it uses
        NettyHttpServletRequest original = freshRequest();
        original.startAsync();
        assertThrows(IllegalStateException.class, original::startAsync);
        assertThrows(IllegalStateException.class, () -> original.startAsync(original, response));

        NettyHttpServletRequest wrapped = freshRequest();
        wrapped.startAsync(wrapped, new HttpServletResponseWrapper(response));
        assertThrows(IllegalStateException.class, () -> wrapped.startAsync(wrapped, response));
        assertThrows(IllegalStateException.class, wrapped::startAsync);
    }

    @Test
    void aListenerHasTheRequestAndResponseItWasRegisteredWith() throws Exception {
        NettyAsyncContext asyncContext = asyncContext();
        HttpServletRequestWrapper firstRequest = new HttpServletRequestWrapper(request);
        HttpServletResponseWrapper firstResponse = new HttpServletResponseWrapper(response);
        HttpServletRequestWrapper secondRequest = new HttpServletRequestWrapper(request);
        HttpServletResponseWrapper secondResponse = new HttpServletResponseWrapper(response);
        List<List<Object>> supplied = new CopyOnWriteArrayList<>();
        asyncContext.addListener(recording(supplied), firstRequest, firstResponse);
        asyncContext.addListener(recording(supplied), secondRequest, secondResponse);
        // registered without a pair: neither is supplied
        asyncContext.addListener(recording(supplied));
        asyncContext.complete();
        asyncContext.whenComplete().get(5, TimeUnit.SECONDS);
        assertEquals(3, supplied.size());
        assertSame(firstRequest, supplied.get(0).get(0));
        assertSame(firstResponse, supplied.get(0).get(1));
        assertSame(secondRequest, supplied.get(1).get(0));
        assertSame(secondResponse, supplied.get(1).get(1));
        assertNull(supplied.get(2).get(0));
        assertNull(supplied.get(2).get(1));
    }

    @Test
    void aListenerCompletingOnTimeoutWaitsForTheOthers() throws Exception {
        NettyAsyncContext asyncContext = asyncContext();
        asyncContext.setTimeout(10);
        CompletableFuture<Void> completion = new CompletableFuture<>();
        asyncContext.addListener(new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                events.add("completer complete");
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                event.getAsyncContext().complete();
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        });
        asyncContext.addListener(new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                events.add("second complete");
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                // the first listener completed the context: the response is not sent yet
                events.add("second timeout, sent " + completion.isDone());
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        });
        asyncContext.whenComplete().whenComplete((done, failure) -> completion.complete(null));
        completion.get(5, TimeUnit.SECONDS);
        assertEquals(List.of("second timeout, sent false", "completer complete", "second complete"), events);
        assertEquals(NettyAsyncContext.State.COMPLETE, asyncContext.state());
    }

    @Test
    void aListenerCompletingOnTimeoutCompletesOnce() throws Exception {
        NettyAsyncContext asyncContext = asyncContext();
        asyncContext.setTimeout(10);
        asyncContext.addListener(listener("listener"));
        asyncContext.addListener(new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                // nothing to do
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                event.getAsyncContext().complete();
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        });
        asyncContext.whenComplete().get(5, TimeUnit.SECONDS);
        assertEquals(List.of("listener timeout", "listener complete"), events);
        assertEquals(NettyAsyncContext.State.COMPLETE, asyncContext.state());
    }

    @Test
    void aTimeoutAndACompletionAtTheSameTimeCompleteOnce() throws Exception {
        ExecutorService racers = Executors.newFixedThreadPool(2);
        try {
            for (int attempt = 0; attempt < 500; attempt++) {
                NettyHttpServletRequest raced = new NettyHttpServletRequest(HttpRequest.GET("/push"),
                    new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
                raced.setAsyncContextFactory(() -> new NettyAsyncContext(raced, response, new ScheduledExecutorTaskScheduler(executor), executor, null));
                NettyAsyncContext asyncContext = (NettyAsyncContext) raced.startAsync();
                AtomicInteger completions = new AtomicInteger();
                AtomicInteger timeouts = new AtomicInteger();
                asyncContext.addListener(counting(completions, timeouts));
                CountDownLatch start = new CountDownLatch(1);
                Future<?> timeout = racers.submit(() -> {
                    start.await();
                    asyncContext.timeout();
                    return null;
                });
                Future<?> completion = racers.submit(() -> {
                    start.await();
                    asyncContext.complete();
                    return null;
                });
                start.countDown();
                timeout.get(5, TimeUnit.SECONDS);
                completion.get(5, TimeUnit.SECONDS);
                assertEquals(1, completions.get(), "completions in attempt " + attempt);
                assertTrue(timeouts.get() <= 1, "timeouts in attempt " + attempt);
                assertTrue(asyncContext.whenComplete().isDone());
            }
        } finally {
            racers.shutdownNow();
        }
    }

    @Test
    void completingSendsTheResponseOnce() throws Exception {
        NettyAsyncContext asyncContext = asyncContext();
        asyncContext.addListener(listener("first"));
        asyncContext.addListener(failingListener(), request, response);
        CompletableFuture<Void> done = asyncContext.whenComplete();
        assertFalse(done.isDone());

        asyncContext.complete();
        asyncContext.complete();
        done.get(5, TimeUnit.SECONDS);
        assertEquals(List.of("first complete"), events);
    }

    @Test
    void theTimeoutCompletesTheRequest() throws Exception {
        NettyAsyncContext asyncContext = asyncContext();
        asyncContext.setTimeout(10);
        assertEquals(10, asyncContext.getTimeout());
        asyncContext.addListener(listener("listener"));
        asyncContext.addListener(failingListener());

        asyncContext.whenComplete().get(5, TimeUnit.SECONDS);
        assertEquals(List.of("listener timeout", "listener complete"), events);
    }

    @Test
    void withoutATimeoutTheRequestWaitsForCompletion() {
        NettyAsyncContext asyncContext = asyncContext();
        asyncContext.setTimeout(0);
        CompletableFuture<Void> done = asyncContext.whenComplete();
        assertFalse(done.isDone());
        asyncContext.complete();
        assertTrue(done.isDone());
    }

    @Test
    void aLongPollThatNeverTimesOutSchedulesNothing() {
        ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
        try {
            NettyAsyncContext asyncContext = asyncContext(timeouts, null);
            asyncContext.longPoll();
            // what Atmosphere asks for when a request is suspended without a timeout
            asyncContext.setTimeout(Integer.MAX_VALUE);
            assertFalse(asyncContext.whenComplete().isDone());
            assertTrue(timeouts.getQueue().isEmpty());
        } finally {
            timeouts.shutdownNow();
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 1000", "2147483647, 1000", "5000, 1000", "500, 500"})
    void aLongPollWaitsNoLongerThanTheLimit(long timeout, long expected) {
        ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
        try {
            NettyAsyncContext asyncContext = asyncContext(timeouts, Duration.ofSeconds(1));
            asyncContext.longPoll();
            asyncContext.setTimeout(timeout);
            asyncContext.whenComplete();
            long delay = ((Delayed) timeouts.getQueue().element()).getDelay(TimeUnit.MILLISECONDS);
            assertTrue(delay <= expected && delay > expected - 400, "delay " + delay);
        } finally {
            timeouts.shutdownNow();
        }
    }

    @Test
    void aClosedConnectionFailsTheRequest() {
        NettyAsyncContext asyncContext = asyncContext();
        CompletableFuture<Void> completion = asyncContext.whenComplete();
        asyncContext.abandoned();
        ExecutionException failure = assertThrows(ExecutionException.class, () -> completion.get(5, TimeUnit.SECONDS));
        assertInstanceOf(ClosedChannelException.class, failure.getCause());
    }

    @ParameterizedTest
    @ValueSource(longs = {5000, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L})
    void anyOtherRequestKeepsItsTimeout(long timeout) {
        for (Duration maxTimeout : new Duration[] {null, Duration.ofSeconds(1)}) {
            ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
            try {
                NettyAsyncContext asyncContext = asyncContext(timeouts, maxTimeout);
                asyncContext.setTimeout(timeout);
                assertFalse(asyncContext.whenComplete().isDone());
                long delay = ((Delayed) timeouts.getQueue().element()).getDelay(TimeUnit.MILLISECONDS);
                assertTrue(delay <= timeout && delay > timeout - 1000, () -> "waits " + delay);
            } finally {
                timeouts.shutdownNow();
            }
        }
    }

    @Test
    void aFailureThatTheExecutorRejectsLeavesTheCallingThread() throws Exception {
        // the caller is the event loop of the connection: the listeners wait for the lock of the session
        NettyAsyncContext asyncContext = rejectingAsyncContext(new NettyHttpServletResponse());
        asyncContext.setTimeout(0);
        CompletableFuture<Thread> notified = new CompletableFuture<>();
        CountDownLatch locked = new CountDownLatch(1);
        asyncContext.addListener(new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                // not called
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                // not called
            }

            @Override
            public void onError(AsyncEvent event) {
                notified.complete(Thread.currentThread());
                try {
                    // bounded, so that the test fails rather than hangs if this is the thread that counts down
                    locked.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        });
        CompletableFuture<Void> done = asyncContext.whenComplete();
        asyncContext.abandoned();
        // returned while the listener waits
        assertNotEquals(Thread.currentThread(), notified.get(5, TimeUnit.SECONDS));
        assertFalse(done.isDone());
        locked.countDown();
        assertThrows(ExecutionException.class, () -> done.get(5, TimeUnit.SECONDS));
    }

    @Test
    void anAbandonedRequestCancelsTheTimeout() {
        ScheduledThreadPoolExecutor timeouts = new ScheduledThreadPoolExecutor(1);
        try {
            NettyAsyncContext asyncContext = asyncContext(timeouts, Duration.ofMinutes(1));
            CompletableFuture<Void> completion = asyncContext.whenComplete();
            Future<?> timeout = (Future<?>) timeouts.getQueue().element();
            asyncContext.abandoned();
            assertThrows(ExecutionException.class, () -> completion.get(5, TimeUnit.SECONDS));
            assertTrue(timeout.isCancelled());
        } finally {
            timeouts.shutdownNow();
        }
    }

    @Test
    void aRequestAbandonedAfterTheResponseChangesNothing() {
        NettyAsyncContext asyncContext = asyncContext();
        CompletableFuture<Void> completion = asyncContext.whenComplete();
        asyncContext.complete();
        asyncContext.abandoned();
        assertFalse(completion.isCompletedExceptionally());
    }

    private NettyAsyncContext asyncContext(ScheduledExecutorService timeouts, Duration maxTimeout) {
        NettyHttpServletRequest fresh = freshRequest();
        fresh.setAsyncContextFactory(() ->
            new NettyAsyncContext(fresh, response, new ScheduledExecutorTaskScheduler(timeouts), executor, maxTimeout));
        return (NettyAsyncContext) fresh.startAsync();
    }

    @Test
    void tasksRunOnTheExecutor() throws Exception {
        CompletableFuture<String> thread = new CompletableFuture<>();
        asyncContext().start(() -> thread.complete(Thread.currentThread().getName()));
        assertNotEquals(Thread.currentThread().getName(), thread.get(5, TimeUnit.SECONDS));
    }

    @Test
    void timeoutsRunOnTheExecutorRatherThanTheScheduler() throws Exception {
        ScheduledExecutorService schedulerExecutor = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "test-scheduler"));
        ExecutorService blockingExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r, "test-blocking"));
        try {
            NettyHttpServletRequest fresh = new NettyHttpServletRequest(HttpRequest.GET("/push"),
                new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
            fresh.setAsyncContextFactory(() -> new NettyAsyncContext(
                fresh, response, new ScheduledExecutorTaskScheduler(schedulerExecutor), blockingExecutor, null));
            NettyAsyncContext asyncContext = (NettyAsyncContext) fresh.startAsync();
            asyncContext.setTimeout(10);
            CompletableFuture<String> timeoutThread = new CompletableFuture<>();
            asyncContext.addListener(new AsyncListener() {
                @Override
                public void onComplete(AsyncEvent event) {
                }

                @Override
                public void onTimeout(AsyncEvent event) {
                    timeoutThread.complete(Thread.currentThread().getName());
                }

                @Override
                public void onError(AsyncEvent event) {
                }

                @Override
                public void onStartAsync(AsyncEvent event) {
                }
            });

            asyncContext.whenComplete().get(5, TimeUnit.SECONDS);
            assertEquals("test-blocking", timeoutThread.get(5, TimeUnit.SECONDS));
        } finally {
            schedulerExecutor.shutdownNow();
            blockingExecutor.shutdownNow();
        }
    }

    @Test
    void aRejectedTimeoutDeletesWhatTheResponseSpooled() throws Exception {
        NettyHttpServletResponse spooling = new NettyHttpServletResponse();
        NettyAsyncContext asyncContext = rejectingAsyncContext(spooling);
        Path spoolFile = spool(spooling);

        asyncContext.setTimeout(10);
        CompletableFuture<Void> done = asyncContext.whenComplete();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> done.get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, failure.getCause());
        assertFalse(Files.exists(spoolFile), "the file of the response is deleted");
    }

    @Test
    void aRejectedTimeoutCompletesTheRequestEvenIfTheSpooledFileCannotBeDeleted() throws Exception {
        NettyHttpServletResponse spooling = new NettyHttpServletResponse();
        NettyAsyncContext asyncContext = rejectingAsyncContext(spooling);
        Path spoolFile = spool(spooling);
        // a directory that is not empty, where the file was, cannot be deleted
        Files.delete(spoolFile);
        Files.createDirectories(spoolFile.resolve("kept"));
        try {
            asyncContext.setTimeout(10);
            CompletableFuture<Void> done = asyncContext.whenComplete();

            ExecutionException failure = assertThrows(ExecutionException.class, () -> done.get(5, TimeUnit.SECONDS));
            assertInstanceOf(RejectedExecutionException.class, failure.getCause());
            // the failure to clean up goes with the failure of the request
            assertEquals(1, failure.getCause().getSuppressed().length);
            assertInstanceOf(UncheckedIOException.class, failure.getCause().getSuppressed()[0]);
        } finally {
            Files.delete(spoolFile.resolve("kept"));
            Files.delete(spoolFile);
        }
    }

    private NettyAsyncContext rejectingAsyncContext(NettyHttpServletResponse response) {
        Executor rejecting = task -> {
            throw new RejectedExecutionException("shut down");
        };
        NettyHttpServletRequest fresh = new NettyHttpServletRequest(HttpRequest.GET("/download"),
            new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/download");
        fresh.setAsyncContextFactory(() -> new NettyAsyncContext(fresh, response, new ScheduledExecutorTaskScheduler(executor), rejecting, null));
        return (NettyAsyncContext) fresh.startAsync();
    }

    /**
     * Writes a body larger than the response keeps in memory, which goes to a temporary file.
     */
    private static Path spool(NettyHttpServletResponse response) throws IOException {
        response.getOutputStream().write(new byte[response.getBufferSize() + 1]);
        Path spoolFile = response.spoolFile();
        assertNotNull(spoolFile);
        assertTrue(Files.exists(spoolFile));
        return spoolFile;
    }

    @Test
    void aRejectedTimeoutFailsTheRequestAndReleasesIt() throws Exception {
        Executor rejecting = task -> {
            throw new RejectedExecutionException("shut down");
        };
        NettyHttpServletRequest fresh = new NettyHttpServletRequest(HttpRequest.GET("/push"),
            new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
        fresh.setAsyncContextFactory(() -> new NettyAsyncContext(fresh, response, new ScheduledExecutorTaskScheduler(executor), rejecting, null));
        NettyAsyncContext asyncContext = (NettyAsyncContext) fresh.startAsync();
        asyncContext.setTimeout(10);
        asyncContext.addListener(listener("listener"));
        // as the runtime does: the body is released once the request completes, normally or not
        CompletableFuture<Boolean> released = new CompletableFuture<>();
        CompletableFuture<Void> done = asyncContext.whenComplete();
        done.whenComplete((ignored, failure) -> released.complete(failure != null));

        assertTrue(released.get(5, TimeUnit.SECONDS), "the request fails");
        ExecutionException failure = assertThrows(ExecutionException.class, () -> done.get(5, TimeUnit.SECONDS));
        assertInstanceOf(RejectedExecutionException.class, failure.getCause());
        assertEquals(NettyAsyncContext.State.COMPLETE, asyncContext.state());
        // a late completion neither tells the listeners again nor changes the outcome
        asyncContext.complete();
        assertEquals(List.of("listener error"), events);
    }

    @Test
    void dispatchingIsNotSupported() {
        NettyAsyncContext asyncContext = asyncContext();
        assertThrows(UnsupportedOperationException.class, asyncContext::dispatch);
        assertThrows(UnsupportedOperationException.class, () -> asyncContext.dispatch("/other"));
        assertThrows(UnsupportedOperationException.class, () -> asyncContext.dispatch(servletContext, "/other"));
        assertThrows(UnsupportedOperationException.class, () -> asyncContext.createListener(AsyncListener.class));
    }

    private NettyHttpServletRequest freshRequest() {
        NettyHttpServletRequest fresh = new NettyHttpServletRequest(HttpRequest.GET("/push"),
            new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
        fresh.setAsyncContextFactory(() -> new NettyAsyncContext(fresh, response, new ScheduledExecutorTaskScheduler(executor), executor, null));
        return fresh;
    }

    private static AsyncListener recording(List<List<Object>> supplied) {
        return new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                supplied.add(Arrays.asList(event.getSuppliedRequest(), event.getSuppliedResponse()));
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                // not called
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        };
    }

    private AsyncListener listener(String name) {
        return new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                events.add(name + " complete");
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                events.add(name + " timeout");
            }

            @Override
            public void onError(AsyncEvent event) {
                events.add(name + " error");
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                events.add(name + " start");
            }
        };
    }

    private static AsyncListener counting(AtomicInteger completions, AtomicInteger timeouts) {
        return new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) {
                completions.incrementAndGet();
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                timeouts.incrementAndGet();
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        };
    }

    private static AsyncListener failingListener() {
        return new AsyncListener() {
            @Override
            public void onComplete(AsyncEvent event) throws IOException {
                throw new IOException("complete");
            }

            @Override
            public void onTimeout(AsyncEvent event) {
                throw new IllegalStateException("timeout");
            }

            @Override
            public void onError(AsyncEvent event) {
                // not called
            }

            @Override
            public void onStartAsync(AsyncEvent event) {
                // not called
            }
        };
    }
}
