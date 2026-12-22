package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.RouterLayout;
import jakarta.inject.Inject;

/**
 * What is injected here is injected into the layouts that extend it.
 */
public abstract class BaseLayout extends Div implements RouterLayout {

    @Inject
    protected GreetingService inherited;

    public GreetingService getInherited() {
        return inherited;
    }
}
