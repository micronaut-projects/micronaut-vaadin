from com.vaadin.flow.component import UI
from micronaut.test.extensions.junit5.annotation import MicronautTest
from micronaut.vaadin.browserless import MicronautBrowserlessTest
from org.junit.jupiter.api import Test

from micronaut.vaadin.docs.scopes.StepOne import StepOne
from micronaut.vaadin.docs.scopes.StepTwo import StepTwo


@MicronautTest
class WizardTest(MicronautBrowserlessTest):

    @Test
    def the_steps_below_the_layout_share_the_wizard(self) -> None:
        # the generic navigate(...) of the Java base waits for micronaut-core#13543: the UI navigates instead
        UI.getCurrent().navigate(StepOne)
        wizard = self.getCurrentView().wizard
        wizard.name = "Micronaut"

        UI.getCurrent().navigate(StepTwo)
        two = self.getCurrentView()
        assert two.wizard is wizard
        assert two.wizard.name == "Micronaut"
