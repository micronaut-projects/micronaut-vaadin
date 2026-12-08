package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.di.Instantiator;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.server.VaadinService;

/**
 * A Java service that a factory method also provides as a bean, declared as the service interface.
 */
public class FactoryMadeInstantiatorFactory implements InstantiatorFactory {

    @Override
    public Instantiator createInstantitor(VaadinService service) {
        // never used: the other factories decline as well
        return null;
    }
}
