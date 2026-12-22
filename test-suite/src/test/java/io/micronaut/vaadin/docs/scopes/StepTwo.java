package io.micronaut.vaadin.docs.scopes;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

@Route(value = "wizard/two", layout = WizardLayout.class)
public class StepTwo extends Div {

    private final Wizard wizard;

    public StepTwo(@RouteScopeOwner(WizardLayout.class) Wizard wizard) {
        this.wizard = wizard;
    }

    public Wizard getWizard() {
        return wizard;
    }
}
