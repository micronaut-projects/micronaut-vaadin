package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.MisplacedViewport;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin validates its annotations against the index of types, as it does against the classes a servlet container finds.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "MisplacedAnnotationTest")
class MisplacedAnnotationTest {

    @Inject
    VaadinStartup startup;

    @Test
    void anAnnotationOfTheShellOnAComponentFailsTheStartup() {
        Exception e = assertThrows(Exception.class, () -> startup.initialize(new MockContext()));
        assertTrue(messages(e).contains(MisplacedViewport.class.getName()), messages(e));
    }

    private static String messages(Throwable e) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
        }
        return messages.toString();
    }
}
