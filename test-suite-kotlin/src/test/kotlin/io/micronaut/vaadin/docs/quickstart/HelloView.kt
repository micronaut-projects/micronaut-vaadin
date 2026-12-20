package io.micronaut.vaadin.docs.quickstart

import com.vaadin.flow.component.html.Div
import com.vaadin.flow.router.Route

// tag::view[]
@Route("")
class HelloView(greetings: GreetingService) : Div() {
    init {
        text = greetings.greet()
    }
}
// end::view[]
