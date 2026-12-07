package io.micronaut.vaadin.docs.scopes

// tag::wizard[]
import io.micronaut.vaadin.annotation.RouteScope
import io.micronaut.vaadin.annotation.RouteScopeOwner

@RouteScope
@RouteScopeOwner(WizardLayout) // <1>
class Wizard {

    String name
}
// end::wizard[]
