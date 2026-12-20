package io.micronaut.vaadin.docs.quickstart

import io.micronaut.test.extensions.spock.annotation.MicronautTest
import jakarta.inject.Inject
import spock.lang.Specification

@MicronautTest(startApplication = false)
class HelloViewTest extends Specification {

    @Inject
    GreetingService greetings

    void "shows the greeting of the service"() {
        expect:
        new HelloView(greetings).text == "Hello from Micronaut"
    }
}
