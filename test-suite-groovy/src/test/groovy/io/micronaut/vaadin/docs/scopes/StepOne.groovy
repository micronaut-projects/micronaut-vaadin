package io.micronaut.vaadin.docs.scopes

// tag::step[]
import com.vaadin.flow.component.html.Div
import com.vaadin.flow.router.Route
import io.micronaut.vaadin.annotation.RouteScopeOwner

@Route(value = "wizard/one", layout = WizardLayout)
class StepOne extends Div {

    final Wizard wizard

    StepOne(@RouteScopeOwner(WizardLayout) Wizard wizard) { // <1>
        this.wizard = wizard
    }
}
// end::step[]
