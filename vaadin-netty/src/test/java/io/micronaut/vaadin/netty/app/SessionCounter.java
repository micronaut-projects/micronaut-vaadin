package io.micronaut.vaadin.netty.app;

import io.micronaut.vaadin.annotation.VaadinSessionScope;
import jakarta.annotation.PreDestroy;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * A session-scoped bean that counts how many times beans of its kind were destroyed.
 */
@VaadinSessionScope
public class SessionCounter {

    public static final AtomicInteger DESTROYED = new AtomicInteger();

    @PreDestroy
    void destroyed() {
        DESTROYED.incrementAndGet();
    }
}
