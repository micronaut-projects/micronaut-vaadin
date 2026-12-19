package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.RouterLayout;
import io.micronaut.context.annotation.Requires;
import io.micronaut.vaadin.annotation.RouteScopeOwner;

@Layout("advised-layout")
@Requires(property = "spec.name", value = "AdvisedRouteTest")
public class AdvisedLayout extends Div implements RouterLayout {

    private final AdvisedLayoutState state;

    public AdvisedLayout(@RouteScopeOwner(AdvisedLayout.class) AdvisedLayoutState state) {
        this.state = state;
    }

    @TestAdvice
    public String layoutLabel() {
        return "layout";
    }

    public AdvisedLayoutState getState() {
        return state;
    }
}
