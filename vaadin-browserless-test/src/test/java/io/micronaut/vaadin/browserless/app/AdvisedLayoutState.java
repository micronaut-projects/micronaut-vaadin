package io.micronaut.vaadin.browserless.app;

import io.micronaut.context.annotation.Requires;
import io.micronaut.vaadin.annotation.RouteScope;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

import java.io.Serializable;

@RouteScope
@RouteScopeOwner(AdvisedLayout.class)
@Requires(property = "spec.name", value = "AdvisedRouteTest")
public class AdvisedLayoutState implements Serializable {

    private static final long serialVersionUID = 1L;
    private String value = "initial";

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
