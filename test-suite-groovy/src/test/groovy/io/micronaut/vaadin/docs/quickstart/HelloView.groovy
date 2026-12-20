package io.micronaut.vaadin.docs.quickstart

import com.vaadin.flow.component.html.Div
import com.vaadin.flow.router.Route

// tag::view[]
@Route("")
class HelloView extends Div {
    HelloView(GreetingService greetings) {
        text = greetings.greet()
    }
}
// end::view[]
