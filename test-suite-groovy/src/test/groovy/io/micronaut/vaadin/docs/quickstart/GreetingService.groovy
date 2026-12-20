package io.micronaut.vaadin.docs.quickstart

import jakarta.inject.Singleton

@Singleton
class GreetingService {
    String greet() {
        "Hello from Micronaut"
    }
}
