package io.micronaut.vaadin.browserless.app.hidden;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;

// in a package that BlockedPackagesTest blocks
@Route("hidden")
public class HiddenView extends Div {
}
