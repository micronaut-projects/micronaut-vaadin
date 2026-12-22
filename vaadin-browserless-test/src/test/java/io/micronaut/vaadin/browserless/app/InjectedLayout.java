package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.ParentLayout;
import com.vaadin.flow.router.RouterLayout;
import jakarta.inject.Inject;

/**
 * A layout that its injected constructor makes a bean, below one that its scope makes a bean.
 */
@ParentLayout(ScopedLayout.class)
public class InjectedLayout extends Div implements RouterLayout {

    private final GreetingService greetingService;

    @Inject
    public InjectedLayout(GreetingService greetingService) {
        this.greetingService = greetingService;
    }

    public GreetingService getGreetingService() {
        return greetingService;
    }
}
