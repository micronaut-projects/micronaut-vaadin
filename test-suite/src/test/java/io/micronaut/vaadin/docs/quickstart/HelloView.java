package io.micronaut.vaadin.docs.quickstart;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;

// tag::view[]
@Route("")
public class HelloView extends Div {
    public HelloView(GreetingService greetings) {
        setText(greetings.greet());
    }
}
// end::view[]
