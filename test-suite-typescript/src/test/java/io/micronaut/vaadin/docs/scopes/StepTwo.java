package io.micronaut.vaadin.docs.scopes;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

@Route(value = "wizard/two", layout = WizardLayout.class)
public class StepTwo extends Div {

    private final WizardState wizard;

    public StepTwo(@RouteScopeOwner(WizardLayout.class) WizardState wizard) {
        this.wizard = wizard;
    }

    public WizardState getWizard() {
        return wizard;
    }
}
