package io.micronaut.vaadin.devmode.app;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

@Route("")
public class HelloView extends VerticalLayout {
    public HelloView(GreetingService greetingService) {
        add(new Span(greetingService.greet("from Vaadin")));
        add(new DetailsBadge());
    }

    /**
     * A custom component, private to the view, no view and no bean: development mode finds its module through the index
     * of the processor. The module is in the development bundle, but no other component of the application uses it.
     */
    @Tag("vaadin-details")
    @JsModule("@vaadin/details/src/vaadin-details.js")
    private static final class DetailsBadge extends Component {
    }
}
