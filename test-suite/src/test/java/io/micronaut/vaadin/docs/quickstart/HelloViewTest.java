package io.micronaut.vaadin.docs.quickstart;

import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@MicronautTest(startApplication = false)
class HelloViewTest {

    @Inject
    GreetingService greetings;

    @Test
    void showsTheGreetingOfTheService() {
        assertEquals("Hello from Micronaut", new HelloView(greetings).getText());
    }
}
