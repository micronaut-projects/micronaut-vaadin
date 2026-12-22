package io.micronaut.vaadin.docs.security;

import com.vaadin.browserless.mocks.MockRequest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.login.LoginForm;
import com.vaadin.flow.router.RouteNotFoundError;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinServletRequest;
import io.micronaut.context.annotation.Property;
import io.micronaut.security.authentication.Authentication;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.MicronautBrowserlessTest;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@MicronautTest
@Property(name = "vaadin.security.enabled", value = "true")
@Property(name = "vaadin.security.login-view", value = "/login")
class AccessControlTest extends MicronautBrowserlessTest {

    @Test
    void anAnonymousVisitorOfAnAdminViewSignsInFirst() {
        navigate("admin", LoginView.class);

        LoginForm form = find(LoginForm.class).single();
        assertEquals("login", form.getAction());
        assertFalse(form.isError());
    }

    @Test
    void theLoginViewShowsAFailedSignIn() {
        navigate("login?error", LoginView.class);

        assertTrue(find(LoginForm.class).single().isError());
    }

    @Test
    void anAdminOpensTheAdminView() {
        signIn("admin", "ADMIN");

        navigate("admin", AdminView.class);

        assertEquals("Hello admin", find(Span.class).single().getText());
    }

    @Test
    void aUserWithoutTheRoleIsDenied() {
        signIn("user", "USER");

        UI.getCurrent().navigate("admin");

        // Vaadin reports the denied access as a view that does not exist: neither the view, the login view, nor an
        // error of another kind
        assertInstanceOf(RouteNotFoundError.class, getCurrentView(), () -> "navigated to " + getCurrentView());
    }

    /**
     * Makes the user, with its roles, the principal of the requests, as Micronaut Security does.
     */
    private static void signIn(String name, String... roles) {
        VaadinServletRequest request = assertInstanceOf(VaadinServletRequest.class, VaadinRequest.getCurrent());
        ServletRequest servletRequest = request.getHttpServletRequest();
        while (servletRequest instanceof ServletRequestWrapper wrapper) {
            servletRequest = wrapper.getRequest();
        }
        MockRequest mock = assertInstanceOf(MockRequest.class, servletRequest);
        mock.setUserPrincipalInt(Authentication.build(name, List.of(roles)));
    }
}
