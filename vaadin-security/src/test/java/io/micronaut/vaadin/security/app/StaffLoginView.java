package io.micronaut.vaadin.security.app;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

// registered at /staff/login, by the prefix of its layout: not the login view of /login
@Route(value = "login", layout = StaffLayout.class)
@AnonymousAllowed
public class StaffLoginView extends Span {
    public StaffLoginView() {
        super("Staff sign in");
    }
}
