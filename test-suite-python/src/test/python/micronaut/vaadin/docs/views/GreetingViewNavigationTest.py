from com.vaadin.flow.component import UI
from com.vaadin.flow.component.button import Button
from com.vaadin.flow.component.html import Span
from com.vaadin.flow.component.textfield import TextField
from micronaut.test.extensions.junit5.annotation import MicronautTest
from micronaut.vaadin.browserless import MicronautBrowserlessTest
from org.junit.jupiter.api import Test

from micronaut.vaadin.docs.views.GreetingView import GreetingView
from micronaut.vaadin.docs.views.VisitCounter import VisitCounter


@MicronautTest
class GreetingViewNavigationTest(MicronautBrowserlessTest):
    """
    GreetingViewTest, the sample of the guide, calls the generic navigate(...), find(...) and test(...) of the Java
    base, which wait for micronaut-core#13543: until then, this test navigates with the UI and reads the components
    of the view.
    """

    @Test
    def greets_the_visitor(self) -> None:
        UI.getCurrent().navigate(GreetingView)
        view = self.getCurrentView()
        assert isinstance(view, GreetingView)
        children = list(view.getChildren().toList())

        next(c for c in children if isinstance(c, TextField)).setValue("Micronaut")
        next(c for c in children if isinstance(c, Button)).click()

        assert next(c for c in children if isinstance(c, Span)).getText() == "Hello Micronaut"
        assert self.getApplicationContext().getBean(VisitCounter).increment() == 2
