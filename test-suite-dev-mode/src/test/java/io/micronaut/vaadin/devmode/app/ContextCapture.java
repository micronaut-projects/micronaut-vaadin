package io.micronaut.vaadin.devmode.app;

import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinContext;
import com.vaadin.flow.server.VaadinServiceInitListener;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

/**
 * Keeps the Vaadin context of the application, when the Vaadin service starts.
 */
@Singleton
@Requires(property = "spec.name", value = "ProductionModeTest")
public class ContextCapture implements VaadinServiceInitListener {

    private volatile VaadinContext context;

    @Override
    public void serviceInit(ServiceInitEvent event) {
        context = event.getSource().getContext();
    }

    public VaadinContext context() {
        return context;
    }
}
