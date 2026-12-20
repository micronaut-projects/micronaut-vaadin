package io.micronaut.vaadin.docs.quickstart;

import jakarta.inject.Singleton;

@Singleton
public class GreetingService {
    public String greet() {
        return "Hello from Micronaut";
    }
}
