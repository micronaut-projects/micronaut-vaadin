from com.vaadin.flow.component.html import Div
from com.vaadin.flow.router import Route

from micronaut.vaadin.docs.quickstart.GreetingService import GreetingService


# tag::view[]
@Route("")
class HelloView(Div):

    def __init__(self, greetings: GreetingService):
        super().__init__()
        self.setText(greetings.greet())
# end::view[]
