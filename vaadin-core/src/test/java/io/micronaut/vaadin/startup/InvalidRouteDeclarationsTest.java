package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import io.micronaut.context.ApplicationContext;
import io.micronaut.vaadin.startup.app.InvalidLayout;
import io.micronaut.vaadin.startup.app.InvalidRoute;
import io.micronaut.vaadin.startup.app.RouteAliasOnlyView;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Invalid route and layout declarations reach Flow's {@code RouteRegistryInitializer} and fail startup.
 */
class InvalidRouteDeclarationsTest {

    @Test
    void nonComponentRouteFailsStartup() {
        assertStartupFails("InvalidRouteTest", InvalidRoute.class.getName());
    }

    @Test
    void nonComponentLayoutFailsStartup() {
        assertStartupFails("InvalidLayoutTest", InvalidLayout.class.getName());
    }

    @Test
    void routeAliasWithoutRouteFailsStartup() {
        assertStartupFails("RouteAliasOnlyTest", RouteAliasOnlyView.class.getName());
    }

    private static void assertStartupFails(String specName, String expectedType) {
        try (ApplicationContext context = ApplicationContext.run(Map.of("spec.name", specName))) {
            VaadinStartup startup = context.getBean(VaadinStartup.class);
            Exception e = assertThrows(Exception.class, () -> startup.initialize(new MockContext()));
            assertTrue(messages(e).contains(expectedType), messages(e));
        }
    }

    private static String messages(Throwable e) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            messages.append(cause.getMessage()).append('\n');
        }
        return messages.toString();
    }
}
