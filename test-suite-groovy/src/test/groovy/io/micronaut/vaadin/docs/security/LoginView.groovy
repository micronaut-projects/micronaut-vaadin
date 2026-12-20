package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.login.LoginForm
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.BeforeEnterEvent
import com.vaadin.flow.router.BeforeEnterObserver
import com.vaadin.flow.router.Route
import com.vaadin.flow.server.auth.AnonymousAllowed

// tag::view[]
@Route("login")
@AnonymousAllowed
class LoginView extends VerticalLayout implements BeforeEnterObserver {

    private final LoginForm login = new LoginForm()

    LoginView() {
        login.action = "login" // <1>
        add(login)
    }

    @Override
    void beforeEnter(BeforeEnterEvent event) {
        login.error = event.location.queryParameters.parameters.containsKey("error") // <2>
    }
}
// end::view[]
