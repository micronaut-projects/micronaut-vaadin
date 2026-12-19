package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.startup.ApplicationConfigurationFactory;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.MicronautApplicationConfigurationFactory;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * Without a factory of its own, the application gets the integration's, which reads the configuration of Micronaut.
 */
@MicronautTest(startApplication = false)
class DefaultApplicationConfigurationFactoryTest {

    @Inject
    VaadinStartup startup;

    @Test
    void theIntegrationFactoryIsTheDefault() throws Exception {
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);
        assertInstanceOf(MicronautApplicationConfigurationFactory.class, lookup.lookup(ApplicationConfigurationFactory.class));
    }
}
