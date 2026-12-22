package io.micronaut.vaadin.e2e.app;

import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsInvokers;

/**
 * JavaScript of the application, in the production bundle.
 */
@JsDefinition
public interface ScriptJs extends JsInvokers {

    @JsExpression("this.title = $0; return this.tagName;")
    PendingJavaScriptResult describe(String title);
}
