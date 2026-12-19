package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.router.Layout;
import io.micronaut.context.annotation.Requires;

// Not a Component or RouterLayout: Flow's RouteRegistryInitializer must reject it at startup
@Layout
@Requires(property = "spec.name", value = "InvalidLayoutTest")
public class InvalidLayout {
}
