package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.router.Route;
import io.micronaut.context.annotation.Requires;

// Not a Component: Flow's RouteRegistryInitializer must reject it at startup
@Route("invalid-route")
@Requires(property = "spec.name", value = "InvalidRouteTest")
public class InvalidRoute {
}
