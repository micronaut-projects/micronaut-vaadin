package io.micronaut.vaadin.docs.security;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;
import io.micronaut.vaadin.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;

// tag::view[]
@Route("admin")
@RolesAllowed("ADMIN")
public class AdminView extends VerticalLayout {
    public AdminView(AuthenticationContext authentication) { // <1>
        add(new Span("Admin area for " + authentication.getName().orElse("nobody")),
            new Button("Log out", event -> authentication.logout())); // <2>
    }
}
// end::view[]
