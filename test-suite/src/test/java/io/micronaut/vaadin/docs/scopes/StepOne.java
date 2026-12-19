package io.micronaut.vaadin.docs.scopes;

// tag::step[]
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

@Route(value = "wizard/one", layout = WizardLayout.class)
public class StepOne extends Div {

    private final Wizard wizard;

    public StepOne(@RouteScopeOwner(WizardLayout.class) Wizard wizard) { // <1>
        this.wizard = wizard;
    }

    public Wizard getWizard() {
        return wizard;
    }
}
// end::step[]
