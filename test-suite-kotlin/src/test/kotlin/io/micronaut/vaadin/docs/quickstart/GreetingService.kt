package io.micronaut.vaadin.docs.quickstart

import jakarta.inject.Singleton

@Singleton
class GreetingService {
    fun greet(): String = "Hello from Micronaut"
}
