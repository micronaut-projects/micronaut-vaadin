package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.ServiceInitCounter;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With {@code vaadin.load-on-startup} off, the servlet is initialized by the first request, once, however many
 * requests arrive together.
 */
@MicronautTest
@Property(name = "spec.name", value = "LazyStartupTest")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.load-on-startup", value = "false")
@Property(name = "vaadin.eager-server-load", value = "true")
class LazyStartupTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    VaadinNettyRuntime runtime;

    @Inject
    ServiceInitCounter initCounter;

    @Test
    void theFirstRequestsInitializeTheServletOnce() throws Exception {
        assertFalse(runtime.isServletInitialized());
        assertEquals(0, initCounter.initializations());
        List<Callable<String>> requests = IntStream.range(0, 8)
            .<Callable<String>>mapToObj(i -> () -> client.toBlocking().retrieve("/"))
            .toList();
        try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
            for (Future<String> response : executor.invokeAll(requests)) {
                String body = response.get();
                assertTrue(body.contains("Hello from Vaadin"), body);
            }
        }
        assertTrue(runtime.isServletInitialized());
        assertEquals(1, initCounter.initializations());
    }
}
