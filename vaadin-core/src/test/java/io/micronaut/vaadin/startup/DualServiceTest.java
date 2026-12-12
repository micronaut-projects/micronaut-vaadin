package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.VaadinServletContext;
import io.micronaut.context.BeanContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.BaseInstantiatorFactory;
import io.micronaut.vaadin.startup.app.DualInstantiatorFactory;
import io.micronaut.vaadin.startup.app.FactoryMadeInstantiatorFactory;
import io.micronaut.vaadin.startup.app.SingleService;
import io.micronaut.vaadin.startup.app.SubInstantiatorFactory;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Inject
    BeanContext beanContext;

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

    @Test
    void aBeanOfAFactoryMethodDeclaringTheServiceIsTheOnlyInstance() throws Exception {
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        List<InstantiatorFactory> factories = lookup.lookupAll(InstantiatorFactory.class).stream()
            .filter(FactoryMadeInstantiatorFactory.class::isInstance)
            .toList();
        assertEquals(1, factories.size(), factories::toString);
        // the bean, whose definition declares the service interface only
        Object factoryMade = beanContext.getBeansOfType(InstantiatorFactory.class).stream()
            .filter(FactoryMadeInstantiatorFactory.class::isInstance)
            .findFirst()
            .orElseThrow();
        assertSame(factoryMade, factories.get(0));
    }

    @Test
    void theLookupOfASingleServiceReturnsTheBeanOfAFactoryMethod() throws Exception {
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        // the Java service is the same implementation as the bean, which the factory method declares as the interface
        assertSame(beanContext.getBean(SingleService.class), lookup.lookup(SingleService.class));
    }

    @Test
    void aJavaServiceAndABeanOfItsSubclassAreBothImplementations() throws Exception {
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        List<Class<?>> types = lookup.lookupAll(InstantiatorFactory.class).stream()
            .filter(BaseInstantiatorFactory.class::isInstance)
            .<Class<?>>map(Object::getClass)
            .toList();
        assertEquals(2, types.size(), types::toString);
        assertTrue(types.contains(BaseInstantiatorFactory.class), types::toString);
        assertTrue(types.contains(SubInstantiatorFactory.class), types::toString);
    }
}
