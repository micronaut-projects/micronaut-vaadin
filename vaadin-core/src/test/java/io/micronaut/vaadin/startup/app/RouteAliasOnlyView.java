package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.router.RouteAlias;
import io.micronaut.context.annotation.Requires;

// @RouteAlias without @Route: Flow's RouteRegistryInitializer must reject it at startup
@RouteAlias("orphan-alias")
@Tag("div")
@Requires(property = "spec.name", value = "RouteAliasOnlyTest")
public class RouteAliasOnlyView extends Component {
}
