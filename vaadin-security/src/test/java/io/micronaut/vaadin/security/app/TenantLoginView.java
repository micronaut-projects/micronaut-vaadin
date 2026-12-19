package io.micronaut.vaadin.security.app;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

@Route("tenant/:tenant/login")
@AnonymousAllowed
public class TenantLoginView extends Span implements BeforeEnterObserver {

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        setText("Sign in to " + event.getRouteParameters().get("tenant").orElse(""));
    }
}
