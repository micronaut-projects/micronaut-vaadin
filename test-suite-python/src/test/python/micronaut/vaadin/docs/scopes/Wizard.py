from micronaut.vaadin.annotation import RouteScope, RouteScopeOwner

from micronaut.vaadin.docs.scopes.WizardLayout import WizardLayout


# tag::wizard[]
@RouteScope
@RouteScopeOwner(WizardLayout)  # <1>
class Wizard:

    def __init__(self):
        self.name: str | None = None
# end::wizard[]
