package io.micronaut.vaadin.docs.scopes;

// tag::wizard[]
import io.micronaut.vaadin.annotation.RouteScope;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

@RouteScope
@RouteScopeOwner(WizardLayout.class) // <1>
public class Wizard {

    private String name;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
// end::wizard[]
