package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.server.startup.DefaultApplicationConfigurationFactory;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

/**
 * The application's own factory of Vaadin's application configuration.
 */
@Singleton
@Requires(property = "spec.name", value = "ApplicationConfigurationFactoryTest")
public class CustomApplicationConfigurationFactory extends DefaultApplicationConfigurationFactory {
}
