package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;

// outside the main layout, so nothing in its chain is route-scoped
@Route(value = "plain", autoLayout = false)
public class PlainView extends Div {
}
