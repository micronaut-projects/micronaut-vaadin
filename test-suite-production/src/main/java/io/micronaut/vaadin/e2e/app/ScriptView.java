package io.micronaut.vaadin.e2e.app;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

/**
 * Runs JavaScript that an interface declares. Only in the production build: the pre-built bundle of development mode has
 * no JavaScript of the application.
 */
@Route("script")
public class ScriptView extends VerticalLayout {

    public ScriptView() {
        Span result = new Span();
        result.setId("script-result");
        Button button = new Button("Run", event -> result.getElement().executeJs(ScriptJs.class)
            .describe("described").then(String.class, result::setText));
        button.setId("script-button");
        add(button, result);
    }
}
