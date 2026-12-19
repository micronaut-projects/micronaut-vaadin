package io.micronaut.vaadin.startup;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.di.Lookup;
import com.vaadin.flow.server.VaadinServletContext;
import io.micronaut.aop.Intercepted;
import io.micronaut.context.BeanContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.AdvisedDualInstantiatorFactory;
import io.micronaut.vaadin.startup.app.AdvisedSingleService;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Advised beans registered as Java SPI providers are deduplicated against their underlying application class.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "AdvisedDualServiceTest")
class AdvisedDualServiceTest {

    @Inject
    VaadinStartup startup;

    @Inject
    AdvisedDualInstantiatorFactory bean;

    @Inject
    BeanContext beanContext;

    @Test
    void lookupAllReturnsOnlyTheAdvisedBean() throws Exception {
        assertInstanceOf(Intercepted.class, bean);
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        List<InstantiatorFactory> factories = lookup.lookupAll(InstantiatorFactory.class).stream()
            .filter(AdvisedDualInstantiatorFactory.class::isInstance)
            .toList();
        assertEquals(1, factories.size(), factories::toString);
        assertSame(bean, factories.getFirst());
    }

    @Test
    void lookupAcceptsTheAdvisedBeanWhenMatchingSpiProviderExists() throws Exception {
        AdvisedSingleService serviceBean = beanContext.getBean(AdvisedSingleService.class);
        assertInstanceOf(Intercepted.class, serviceBean);
        MockContext servletContext = new MockContext();
        startup.initialize(servletContext);
        Lookup lookup = new VaadinServletContext(servletContext).getAttribute(Lookup.class);

        assertSame(serviceBean, lookup.lookup(AdvisedSingleService.class));
    }
}
