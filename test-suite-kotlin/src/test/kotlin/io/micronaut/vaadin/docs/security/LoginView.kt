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
class LoginView : VerticalLayout(), BeforeEnterObserver {

    private val login = LoginForm()

    init {
        login.action = "login" // <1>
        add(login)
    }

    override fun beforeEnter(event: BeforeEnterEvent) {
        login.isError = event.location.queryParameters.parameters.containsKey("error") // <2>
    }
}
// end::view[]
