/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.vaadin.netty;

import io.micronaut.scheduling.TaskScheduler;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The asynchronous context of a request on Netty: the response is sent when {@link #complete()} is
 * called, or when the timeout expires. Atmosphere uses it for push over long polling: the request
 * waits, without holding a thread, until there is something to push.
 *
 * <p>One lifecycle state coordinates the timeout and the completion: the listeners are told of the
 * timeout at most once, and of the completion exactly once, whichever comes first.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyAsyncContext implements AsyncContext {

    private static final Logger LOG = LoggerFactory.getLogger(NettyAsyncContext.class);
    private static final long DEFAULT_TIMEOUT = 30_000;

    /**
     * The lifecycle of the context.
     */
    enum State {
        /**
         * Started, neither timed out nor complete.
         */
        STARTED,
        /**
         * The timeout expired, and the listeners are being told.
         */
        TIMING_OUT,
        /**
         * Complete: the response can be sent.
         */
        COMPLETE
    }

    private final NettyHttpServletRequest request;
    private final NettyHttpServletResponse response;
    private final TaskScheduler scheduler;
    private final Executor executor;
    private final CompletableFuture<Void> completion = new CompletableFuture<>();
    private final List<Registration> listeners = new CopyOnWriteArrayList<>();
    private final AtomicReference<State> state = new AtomicReference<>(State.STARTED);
    private final AtomicReference<@Nullable ScheduledFuture<?>> timeoutTask = new AtomicReference<>();
    private volatile long timeout = DEFAULT_TIMEOUT;
    private volatile boolean longPoll;
    private final @Nullable Duration maxTimeout;
    private final AtomicReference<Supplied> supplied;

    /**
     * @param request    The request
     * @param response   Its response
     * @param scheduler  Schedules the timeout
     * @param executor   Runs the listeners when the request times out or fails
     * @param maxTimeout The longest a request of long polling waits, whatever its timeout, if there is a limit
     */
    NettyAsyncContext(NettyHttpServletRequest request,
                      NettyHttpServletResponse response,
                      TaskScheduler scheduler,
                      Executor executor,
                      @Nullable Duration maxTimeout) {
        this.maxTimeout = maxTimeout;
        this.request = request;
        this.response = response;
        this.scheduler = scheduler;
        this.executor = executor;
        this.supplied = new AtomicReference<>(new Supplied(request, response));
    }

    /**
     * Uses the request and the response that the application passed to
     * {@link ServletRequest#startAsync(ServletRequest, ServletResponse)}, which may wrap the originals.
     *
     * @param servletRequest  The request
     * @param servletResponse The response
     */
    void use(ServletRequest servletRequest, ServletResponse servletResponse) {
        supplied.set(new Supplied(servletRequest, servletResponse));
    }

    /**
     * Uses the original request and response, for {@link ServletRequest#startAsync()}.
     */
    void useOriginals() {
        use(request, response);
    }

    /**
     * Starts the timeout, once the servlet returned from serving the request.
     *
     * @return Completes when the response can be sent
     */
    CompletableFuture<Void> whenComplete() {
        Duration delay = effectiveTimeout();
        if (delay != null && state.get() == State.STARTED) {
            ScheduledFuture<?> task;
            try {
                task = scheduler.schedule(delay, this::dispatchTimeout);
            } catch (RejectedExecutionException e) {
                failed(e);
                return completion;
            }
            timeoutTask.set(task);
            // completed while the timeout was scheduled
            if (state.get() == State.COMPLETE) {
                task.cancel(false);
            }
        }
        return completion;
    }

    /**
     * Tells the context that Atmosphere suspended the request, until there is something to push. It asks for the largest
     * integer when the request has no timeout, and the client polls again when its poll ends, so the poll ends before the
     * server closes its connection. The timeout of any other request is the one the application asked for.
     */
    void longPoll() {
        longPoll = true;
    }

    /**
     * @return How long the request waits at most, {@code null} to wait until it completes
     */
    private @Nullable Duration effectiveTimeout() {
        long millis = timeout;
        Duration requested = millis <= 0 || longPoll && millis == Integer.MAX_VALUE ? null : Duration.ofMillis(millis);
        if (!longPoll || maxTimeout == null) {
            return requested;
        }
        return requested == null || maxTimeout.compareTo(requested) < 0 ? maxTimeout : requested;
    }

    /**
     * The client went away: it closed the connection of the request, or reset its HTTP/2 stream. Nobody receives the
     * response, so the request fails instead of waiting.
     */
    void abandoned() {
        if (state.get() != State.STARTED) {
            return;
        }
        ClosedChannelException failure = new ClosedChannelException();
        try {
            executor.execute(() -> failed(failure));
        } catch (RejectedExecutionException e) {
            failOnNewThread(failure);
        }
    }

    /**
     * Fails the request when the executor rejects the task that would. The caller may be an event loop, which must not
     * wait for the lock of the session, that the listeners take, nor delete a file.
     */
    private void failOnNewThread(Throwable failure) {
        Thread.ofVirtual().name("vaadin-async-failure").start(() -> failed(failure));
    }

    /**
     * @return The state of the context
     */
    State state() {
        return state.get();
    }

    @Override
    public ServletRequest getRequest() {
        return supplied.get().request();
    }

    @Override
    public ServletResponse getResponse() {
        return supplied.get().response();
    }

    @Override
    public boolean hasOriginalRequestAndResponse() {
        Supplied current = supplied.get();
        return current.request() == request && current.response() == response;
    }

    @Override
    public void dispatch() {
        throw new UnsupportedOperationException("Dispatching is not supported by Vaadin on the Netty server of Micronaut");
    }

    @Override
    public void dispatch(String path) {
        dispatch();
    }

    @Override
    public void dispatch(ServletContext context, String path) {
        dispatch();
    }

    @Override
    public void complete() {
        // while the timeout tells the listeners, the context completes once all of them were told
        if (state.compareAndSet(State.STARTED, State.COMPLETE)) {
            completed();
        }
    }

    private void cancelTimeout() {
        ScheduledFuture<?> task = timeoutTask.get();
        if (task != null) {
            task.cancel(false);
        }
    }

    private void completed() {
        cancelTimeout();
        for (Registration registration : listeners) {
            try {
                registration.listener().onComplete(event(registration));
            } catch (IOException | RuntimeException e) {
                LOG.debug("An asynchronous listener failed on completion", e);
            }
        }
        completion.complete(null);
    }

    @Override
    public void start(Runnable runnable) {
        executor.execute(runnable);
    }

    @Override
    public void addListener(AsyncListener listener) {
        listeners.add(new Registration(listener, null, null));
    }

    @Override
    public void addListener(AsyncListener listener, ServletRequest servletRequest, ServletResponse servletResponse) {
        // its events carry the request and the response it was registered with
        listeners.add(new Registration(listener, servletRequest, servletResponse));
    }

    @Override
    public <T extends AsyncListener> T createListener(Class<T> clazz) {
        throw new UnsupportedOperationException("Creating listeners is not supported by Vaadin on the Netty server of Micronaut");
    }

    @Override
    public void setTimeout(long timeout) {
        this.timeout = timeout;
    }

    @Override
    public long getTimeout() {
        return timeout;
    }

    /**
     * The timeout expired: the listeners are told, unless the context completed first, and then the context completes,
     * even when a listener completed it while the others were still to be told.
     */
    void timeout() {
        if (!state.compareAndSet(State.STARTED, State.TIMING_OUT)) {
            return;
        }
        for (Registration registration : listeners) {
            try {
                registration.listener().onTimeout(event(registration));
            } catch (IOException | RuntimeException e) {
                LOG.debug("An asynchronous listener failed on timeout", e);
            }
        }
        state.set(State.COMPLETE);
        completed();
    }

    /**
     * Runs the timeout on the executor. If the executor rejects it, the request fails rather than waiting forever: the
     * listeners are told of the error and the completion fails, so that the runtime releases the body of the request.
     */
    private void dispatchTimeout() {
        try {
            executor.execute(this::timeout);
        } catch (RejectedExecutionException e) {
            failOnNewThread(e);
        }
    }

    /**
     * The request failed before it completed: the listeners are told of the error, at most once, and the completion
     * fails, after what the response spooled to a file is deleted. A context that completed or timed out first is
     * left as it is.
     *
     * @param failure The failure
     */
    void failed(Throwable failure) {
        if (!state.compareAndSet(State.STARTED, State.COMPLETE)) {
            return;
        }
        cancelTimeout();
        LOG.debug("An asynchronous request failed before it completed", failure);
        for (Registration registration : listeners) {
            try {
                registration.listener().onError(new AsyncEvent(this, registration.request(), registration.response(), failure));
            } catch (IOException | RuntimeException e) {
                LOG.debug("An asynchronous listener failed on error", e);
            }
        }
        try {
            // the response is not sent: what it spooled to a file is deleted
            response.discard();
        } catch (RuntimeException e) {
            // the request still completes, and the failure to clean up goes with the failure of the request
            failure.addSuppressed(e);
        } finally {
            completion.completeExceptionally(failure);
        }
    }

    private AsyncEvent event(Registration registration) {
        // a listener registered without a request and a response has none supplied: its events carry null for both
        ServletRequest registeredRequest = registration.request();
        ServletResponse registeredResponse = registration.response();
        if (registeredRequest != null && registeredResponse != null) {
            return new AsyncEvent(this, registeredRequest, registeredResponse);
        }
        return new AsyncEvent(this, null, null);
    }

    /**
     * The request and the response of the context, as the application supplied them: set together.
     *
     * @param request  The request
     * @param response The response
     */
    private record Supplied(ServletRequest request, ServletResponse response) {
    }

    /**
     * A listener, with the request and the response it was registered with, if any.
     *
     * @param listener The listener
     * @param request  The request of its events
     * @param response The response of its events
     */
    private record Registration(AsyncListener listener, @Nullable ServletRequest request, @Nullable ServletResponse response) {
    }
}
