package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.html.Span
import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.spock.annotation.MicronautTest
import jakarta.inject.Inject
import spock.lang.Specification

@MicronautTest(startApplication = false)
class AdminViewTest extends Specification {

    @Inject
    BeanContext beanContext

    void "the view is a bean that greets the user and offers to log out"() {
        when:
        AdminView view = beanContext.getBean(AdminView)

        then: 'without a Vaadin request, nobody is signed in'
        (view.getComponentAt(0) as Span).text == "Admin area for nobody"
        (view.getComponentAt(1) as Button).text == "Log out"
    }
}
