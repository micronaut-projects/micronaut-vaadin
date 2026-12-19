package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.MisplacedColorScheme;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Flow 25.3.2 validates {@code @ColorScheme} during application-shell initialization.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "MisplacedColorSchemeTest")
class MisplacedColorSchemeTest {

    @Inject
    VaadinStartup startup;

    @Test
    void colorSchemeOnAComponentFailsTheStartup() {
        Exception e = assertThrows(Exception.class, () -> startup.initialize(new MockContext()));
        assertTrue(messages(e).contains(MisplacedColorScheme.class.getName()), messages(e));
    }

    private static String messages(Throwable e) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
        }
        return messages.toString();
    }
}
