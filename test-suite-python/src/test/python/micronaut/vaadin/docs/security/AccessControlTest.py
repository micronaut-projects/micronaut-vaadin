from com.vaadin.flow.component import UI
from micronaut.context.annotation import Property
from micronaut.test.extensions.junit5.annotation import MicronautTest
from micronaut.vaadin.browserless import MicronautBrowserlessTest
from org.junit.jupiter.api import Test

from micronaut.vaadin.docs.security.LoginView import LoginView


@MicronautTest
@Property(name="vaadin.security.enabled", value="true")
@Property(name="vaadin.security.login-view", value="/login")
class AccessControlTest(MicronautBrowserlessTest):

    # the generic navigate(...) and find(...) of the Java base wait for micronaut-core#13543: the UI navigates, and
    # the current view is read instead

    @Test
    def an_anonymous_visitor_of_an_admin_view_signs_in_first(self) -> None:
        UI.getCurrent().navigate("admin")

        view = self.getCurrentView()
        assert isinstance(view, LoginView)
        assert view.login.getAction() == "login"
        assert not view.login.isError()

    @Test
    def the_login_view_shows_a_failed_sign_in(self) -> None:
        UI.getCurrent().navigate("login?error")

        view = self.getCurrentView()
        assert isinstance(view, LoginView)
        assert view.login.isError()
