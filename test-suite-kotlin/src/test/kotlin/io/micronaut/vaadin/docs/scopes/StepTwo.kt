package io.micronaut.vaadin.docs.scopes

import com.vaadin.flow.component.html.Div
import com.vaadin.flow.router.Route
import io.micronaut.vaadin.annotation.RouteScopeOwner

@Route(value = "wizard/two", layout = WizardLayout::class)
class StepTwo(@RouteScopeOwner(WizardLayout::class) val wizard: Wizard) : Div()
