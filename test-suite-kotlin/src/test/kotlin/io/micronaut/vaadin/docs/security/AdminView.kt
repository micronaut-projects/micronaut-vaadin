package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.html.Span
import com.vaadin.flow.component.orderedlayout.VerticalLayout
import com.vaadin.flow.router.Route
import io.micronaut.vaadin.security.AuthenticationContext
import jakarta.annotation.security.RolesAllowed

// tag::view[]
@Route("admin")
@RolesAllowed("ADMIN")
class AdminView(authentication: AuthenticationContext) : VerticalLayout() { // <1>
    init {
        add(Span("Admin area for " + authentication.name.orElse("nobody")),
            Button("Log out") { authentication.logout() }) // <2>
    }
}
// end::view[]
