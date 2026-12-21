package io.micronaut.vaadin.docs.quickstart

import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.spock.annotation.MicronautTest
import jakarta.inject.Inject
import spock.lang.Specification

@MicronautTest(startApplication = false)
class HelloViewTest extends Specification {

    @Inject
    BeanContext beanContext

    void "the view is a bean that shows the greeting of the service"() {
        expect:
        beanContext.getBean(HelloView).text == "Hello from Micronaut"
    }
}
