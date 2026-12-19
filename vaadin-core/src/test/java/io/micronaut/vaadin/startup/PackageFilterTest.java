package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.startup.ApplicationRouteRegistry;
import io.micronaut.context.ApplicationContext;
import io.micronaut.vaadin.startup.app.HomeView;
import io.micronaut.vaadin.startup.app.ReportsView;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code vaadin.allowed-packages} and {@code vaadin.blocked-packages} select the Vaadin types of the index.
 */
class PackageFilterTest {

    private static final String APP = HomeView.class.getPackageName();

    @Test
    void blockedPackagesAreLeftOut() throws Exception {
        try (ApplicationContext context = ApplicationContext.run(Map.of("vaadin.blocked-packages", APP))) {
            assertEquals(Set.of(), context.getBean(VaadinTypeIndex.class).getRoutes());
            assertTrue(registeredRoutes(context).isEmpty());
        }
    }

    @Test
    void onlyAllowedPackagesAreSearched() throws Exception {
        try (ApplicationContext context = ApplicationContext.run(Map.of("vaadin.allowed-packages", "io.micronaut.vaadin.startup"))) {
            assertEquals(Set.of(HomeView.class, ReportsView.class), context.getBean(VaadinTypeIndex.class).getRoutes());
        }
        try (ApplicationContext context = ApplicationContext.run(Map.of("vaadin.allowed-packages", "io.micronaut.vaadin.startupx"))) {
            assertEquals(Set.of(), context.getBean(VaadinTypeIndex.class).getRoutes());
        }
    }

    private static Set<?> registeredRoutes(ApplicationContext context) throws Exception {
        MockContext servletContext = new MockContext();
        context.getBean(VaadinStartup.class).initialize(servletContext);
        return Set.copyOf(ApplicationRouteRegistry.getInstance(new VaadinServletContext(servletContext)).getRegisteredRoutes());
    }
}
