package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.startup.ApplicationConfigurationFactory;
import io.micronaut.context.BeanContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.MicronautApplicationConfigurationFactory;
import io.micronaut.vaadin.startup.app.CustomApplicationConfigurationFactory;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * The application's own factory of Vaadin's application configuration wins over the integration's.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "ApplicationConfigurationFactoryTest")
class ApplicationConfigurationFactoryTest {

    @Inject
    BeanContext beanContext;

    @Inject
    VaadinStartup startup;

    @Test
    void theApplicationFactoryWins() throws Exception {
        assertFalse(beanContext.containsBean(MicronautApplicationConfigurationFactory.class));
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);
        assertInstanceOf(CustomApplicationConfigurationFactory.class, lookup.lookup(ApplicationConfigurationFactory.class));
    }
}
