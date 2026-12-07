package io.micronaut.vaadin.docs.scopes

// tag::wizard[]
import io.micronaut.vaadin.annotation.RouteScope
import io.micronaut.vaadin.annotation.RouteScopeOwner

@RouteScope
@RouteScopeOwner(WizardLayout::class) // <1>
open class Wizard {

    open var name: String? = null
}
// end::wizard[]
