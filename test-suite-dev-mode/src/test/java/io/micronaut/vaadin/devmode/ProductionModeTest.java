package io.micronaut.vaadin.devmode;

import com.vaadin.base.devserver.DevModeHandlerManagerImpl;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.devmode.app.ContextCapture;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * In production mode, development mode does not start, even with vaadin-dev-server on the classpath: its watchers
 * would have no project to watch.
 */
@MicronautTest
@Property(name = "spec.name", value = "ProductionModeTest")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class ProductionModeTest {

    @Inject
    ContextCapture capture;

    @Test
    void developmentModeDoesNotStart() {
        assertNotNull(capture.context(), "The Vaadin service did not start");
        assertFalse(DevModeHandlerManagerImpl.isDevModeAlreadyStarted(capture.context()));
    }
}
