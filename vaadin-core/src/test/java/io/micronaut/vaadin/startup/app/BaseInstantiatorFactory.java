package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.di.Instantiator;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.server.VaadinService;

/**
 * A service implementation that is a Java service only, and the superclass of a bean: both are implementations.
 */
public class BaseInstantiatorFactory implements InstantiatorFactory {

    @Override
    public Instantiator createInstantitor(VaadinService service) {
        // never used: the other factories decline as well
        return null;
    }
}
