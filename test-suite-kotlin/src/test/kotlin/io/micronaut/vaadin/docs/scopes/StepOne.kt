package io.micronaut.vaadin.docs.scopes

// tag::step[]
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.router.Route
import io.micronaut.vaadin.annotation.RouteScopeOwner

@Route(value = "wizard/one", layout = WizardLayout::class)
class StepOne(@RouteScopeOwner(WizardLayout::class) val wizard: Wizard) : Div() // <1>
// end::step[]
