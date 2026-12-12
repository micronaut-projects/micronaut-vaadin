package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.di.Instantiator;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.server.VaadinService;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

// a bean, and a Java service in META-INF/services: it creates no instantiator, so other tests keep Vaadin's
@Singleton
@Requires(property = "spec.name", value = "DualServiceTest")
public class DualInstantiatorFactory implements InstantiatorFactory {

    @Override
    public Instantiator createInstantitor(VaadinService service) {
        return null;
    }
}
