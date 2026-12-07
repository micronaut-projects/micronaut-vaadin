package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.VaadinServletContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.DualInstantiatorFactory;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A service implementation that is a bean and a Java service as well.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "DualServiceTest")
class DualServiceTest {

    @Inject
    VaadinStartup startup;

    @Inject
    DualInstantiatorFactory bean;

    @Test
    void theLookupReturnsTheBeanOnly() throws Exception {
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        List<InstantiatorFactory> factories = lookup.lookupAll(InstantiatorFactory.class).stream()
            .filter(DualInstantiatorFactory.class::isInstance)
            .toList();
        assertEquals(1, factories.size(), factories::toString);
        assertSame(bean, factories.get(0));
    }
}
