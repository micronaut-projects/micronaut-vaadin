package io.micronaut.vaadin.docs.quickstart

import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import jakarta.inject.Inject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@MicronautTest(startApplication = false)
class HelloViewTest {

    @Inject
    lateinit var greetings: GreetingService

    @Test
    fun showsTheGreetingOfTheService() {
        assertEquals("Hello from Micronaut", HelloView(greetings).text)
    }
}
