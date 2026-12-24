// tag::wizard[]
import { OneObject } from "java:io.micronaut.context.typescript";
import { RouteScope, RouteScopeOwner } from "java:io.micronaut.vaadin.annotation";
import { WizardLayout, WizardState } from "java:io.micronaut.vaadin.docs.scopes";

@RouteScope
@RouteScopeOwner(WizardLayout) // <1>
@OneObject
export class Wizard implements WizardState {

    private name = "";

    getName(): string {
        return this.name;
    }

    setName(name: string): void {
        this.name = name;
    }
}
// end::wizard[]
