package io.micronaut.vaadin.devmode.app;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dependency.JsModule;

/**
 * A custom component, no view and no bean, used inside a view: development mode finds its module through the index of
 * the processor. The module is in the development bundle, but no other component of the application uses it.
 */
@Tag("vaadin-details")
@JsModule("@vaadin/details/src/vaadin-details.js")
public class DetailsBadge extends Component {
}
