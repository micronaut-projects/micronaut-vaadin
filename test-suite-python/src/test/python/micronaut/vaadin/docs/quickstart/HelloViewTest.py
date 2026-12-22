from typing import Annotated

from jakarta.inject import Inject
from micronaut.context import BeanContext
from micronaut.test.extensions.junit5.annotation import MicronautTest
from org.junit.jupiter.api import Test

from micronaut.vaadin.docs.quickstart.HelloView import HelloView


@MicronautTest(startApplication=False)
class HelloViewTest:

    bean_context: Annotated[BeanContext, Inject]

    @Test
    def the_view_is_a_bean_that_shows_the_greeting_of_the_service(self) -> None:
        assert self.bean_context.getBean(HelloView).getText() == "Hello from Micronaut"
