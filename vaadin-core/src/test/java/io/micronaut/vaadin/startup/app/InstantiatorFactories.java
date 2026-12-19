package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.di.InstantiatorFactory;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

/**
 * Provides a Java service as a bean of the service interface.
 */
@Factory
@Requires(property = "spec.name", value = "DualServiceTest")
public class InstantiatorFactories {

    @Singleton
    InstantiatorFactory factoryMade() {
        return new FactoryMadeInstantiatorFactory();
    }

    @Singleton
    SingleService singleService() {
        return new FactoryMadeSingleService();
    }
}
