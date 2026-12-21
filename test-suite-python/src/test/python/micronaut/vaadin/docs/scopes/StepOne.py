from typing import Annotated

from com.vaadin.flow.component.html import Div
from com.vaadin.flow.router import Route
from micronaut.vaadin.annotation import RouteScopeOwner

from micronaut.vaadin.docs.scopes.Wizard import Wizard
from micronaut.vaadin.docs.scopes.WizardLayout import WizardLayout


# tag::step[]
@Route(value="wizard/one", layout=WizardLayout)
class StepOne(Div):

    def __init__(self, wizard: Annotated[Wizard, RouteScopeOwner(WizardLayout)]):  # <1>
        super().__init__()
        self.wizard = wizard
# end::step[]
