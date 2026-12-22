package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.RouterLayout;
import io.micronaut.vaadin.annotation.UIScope;

/**
 * A layout that its scope makes a bean, besides the interface it implements.
 */
@UIScope
public class ScopedLayout extends Div implements RouterLayout {
}
