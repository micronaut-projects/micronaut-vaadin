package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts how many times the Vaadin service was initialized.
 */
@Singleton
@Requires(property = "spec.name", value = "LazyStartupTest")
public class ServiceInitCounter implements VaadinServiceInitListener {

    private final AtomicInteger initializations = new AtomicInteger();

    @Override
    public void serviceInit(ServiceInitEvent event) {
        initializations.incrementAndGet();
    }

    public int initializations() {
        return initializations.get();
    }
}
