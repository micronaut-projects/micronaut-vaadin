package io.micronaut.vaadin.browserless.app;

import io.micronaut.context.annotation.Requires;
import io.micronaut.vaadin.annotation.RouteScope;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

import java.io.Serializable;

/**
 * A route-scoped bean of {@link AdvisedLayout} that no component injects, so that it is first created by a lookup.
 */
@RouteScope
@RouteScopeOwner(AdvisedLayout.class)
@Requires(property = "spec.name", value = "AdvisedRouteTest")
public class AdvisedLayoutDetails implements Serializable {

    private static final long serialVersionUID = 1L;
}
