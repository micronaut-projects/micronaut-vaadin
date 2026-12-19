package io.micronaut.vaadin.servlet.app;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

/**
 * A view at a path excluded from Vaadin: it renders only if an excluded request reaches Vaadin.
 */
@Route("excluded/page")
public class ExcludedView extends VerticalLayout {
    public ExcludedView() {
        add(new Span("Excluded view"));
    }
}
