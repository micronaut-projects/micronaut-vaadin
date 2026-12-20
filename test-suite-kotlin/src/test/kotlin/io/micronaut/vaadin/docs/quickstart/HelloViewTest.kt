package io.micronaut.vaadin.docs.quickstart

import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import jakarta.inject.Inject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@MicronautTest(startApplication = false)
class HelloViewTest {

    @Inject
    lateinit var beanContext: BeanContext

    @Test
    fun theViewIsABeanThatShowsTheGreetingOfTheService() {
        assertEquals("Hello from Micronaut", beanContext.getBean(HelloView::class.java).text)
    }
}
