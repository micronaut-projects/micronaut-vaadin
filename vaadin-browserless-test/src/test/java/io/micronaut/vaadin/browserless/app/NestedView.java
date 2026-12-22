package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;

@Route(value = "nested", layout = InheritingLayout.class)
public class NestedView extends Div {
}
