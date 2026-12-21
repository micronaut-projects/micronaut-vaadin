package io.micronaut.vaadin.servlet;

import io.micronaut.context.ApplicationContext;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.vaadin.startup.VaadinStartup;
import io.micronaut.vaadin.startup.VaadinTypeIndex;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The initializer created without an HTTP server configuration applies the one of its application context.
 */
class InitializerServerConfigurationTest {

    @Test
    void theInitializerAppliesTheServerConfigurationOfItsContext() {
        try (ApplicationContext context = ApplicationContext.run(Map.of(
            "micronaut.server.max-request-size", "1234",
            "micronaut.server.multipart.enabled", "false"))) {
            VaadinConfigurationProperties properties = new VaadinConfigurationProperties();
            VaadinStartup startup = new VaadinStartup(context, new VaadinTypeIndex(context, properties));

            VaadinServletInitializer initializer = new VaadinServletInitializer(context, properties, startup);

            assertEquals(1234L, initializer.serverConfiguration().getMaxRequestSize());
            assertNull(VaadinServletInitializer.multipartConfig(initializer.serverConfiguration()));
        }
    }
}
