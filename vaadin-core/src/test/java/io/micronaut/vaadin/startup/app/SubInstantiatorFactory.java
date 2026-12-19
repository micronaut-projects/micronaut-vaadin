package io.micronaut.vaadin.startup.app;

import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

/**
 * A bean that extends a Java service: another implementation than its superclass.
 */
@Singleton
@Requires(property = "spec.name", value = "DualServiceTest")
public class SubInstantiatorFactory extends BaseInstantiatorFactory {
}
