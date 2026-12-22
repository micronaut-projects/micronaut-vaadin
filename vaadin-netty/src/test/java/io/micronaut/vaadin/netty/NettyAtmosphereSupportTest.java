package io.micronaut.vaadin.netty;

import io.micronaut.http.HttpRequest;
import io.micronaut.scheduling.ScheduledExecutorTaskScheduler;
import io.micronaut.vaadin.MicronautVaadinServlet;
import org.atmosphere.cpr.ApplicationConfig;
import org.atmosphere.cpr.AtmosphereFramework;
import org.atmosphere.cpr.AtmosphereHandler;
import org.atmosphere.cpr.AtmosphereRequestImpl;
import org.atmosphere.cpr.AtmosphereResource;
import org.atmosphere.cpr.AtmosphereResourceEvent;
import org.atmosphere.cpr.AtmosphereResponseImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Suspending and resuming the requests of long polling.
 */
class NettyAtmosphereSupportTest {

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private final AtomicReference<AtmosphereResource> suspended = new AtomicReference<>();
    private final AtmosphereFramework framework = new AtmosphereFramework(false, false);
    private final NettyServletRegistration registration =
        new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*"));
    private final NettyServletContext servletContext = new NettyServletContext(getClass().getClassLoader(), registration);

    @BeforeEach
    void start() throws Exception {
        framework.addInitParameter(ApplicationConfig.PROPERTY_COMET_SUPPORT, NettyAtmosphereSupport.class.getName());
        framework.addInitParameter(ApplicationConfig.ANALYTICS, "false");
        framework.addAtmosphereHandler("/*", new AtmosphereHandler() {
            @Override
            public void onRequest(AtmosphereResource resource) {
                suspended.set(resource);
                resource.suspend(-1);
            }

            @Override
            public void onStateChange(AtmosphereResourceEvent event) {
                // nothing to write
            }

            @Override
            public void destroy() {
                // nothing to release
            }
        });
        framework.init(registration.toServletConfig(servletContext));
    }

    @AfterEach
    void stop() {
        framework.destroy();
        executor.shutdownNow();
    }

    @Test
    void aResumedRequestCompletes() throws Exception {
        CompletableFuture<Void> completion = poll(() -> { });
        assertFalse(completion.isDone());
        suspended.get().resume();
        completion.get(5, TimeUnit.SECONDS);
    }

    @Test
    void aRequestResumedWhileItIsSuspendedCompletes() throws Exception {
        // another thread pushes after Atmosphere decided to suspend the request, and before it kept the asynchronous
        // context that resuming completes: nothing resumes the request again
        CompletableFuture<Void> completion = poll(() -> CompletableFuture.runAsync(() -> suspended.get().resume(), executor).join());
        completion.get(5, TimeUnit.SECONDS);
        assertTrue(suspended.get().isResumed());
    }

    private CompletableFuture<Void> poll(Runnable whileSuspending) throws Exception {
        NettyHttpServletRequest request = new NettyHttpServletRequest(HttpRequest.GET("/push?X-Atmosphere-Transport=long-polling"),
            new ByteArrayInputStream(new byte[0]), servletContext, new TestSessionStore(), "", "/push");
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        request.setAsyncContextFactory(() -> {
            whileSuspending.run();
            return new NettyAsyncContext(request, response, new ScheduledExecutorTaskScheduler(executor), executor, null);
        });
        framework.doCometSupport(AtmosphereRequestImpl.wrap(request), AtmosphereResponseImpl.wrap(response));
        return request.asyncContext().whenComplete();
    }
}
