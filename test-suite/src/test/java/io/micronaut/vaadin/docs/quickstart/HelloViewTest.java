package io.micronaut.vaadin.docs.quickstart;

import io.micronaut.context.BeanContext;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@MicronautTest(startApplication = false)
class HelloViewTest {

    @Inject
    BeanContext beanContext;

    @Test
    void theViewIsABeanThatShowsTheGreetingOfTheService() {
        assertEquals("Hello from Micronaut", beanContext.getBean(HelloView.class).getText());
    }
}
