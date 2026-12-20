package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.login.LoginForm
import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.spock.annotation.MicronautTest
import jakarta.inject.Inject
import spock.lang.Specification

@MicronautTest(startApplication = false)
class LoginViewTest extends Specification {

    @Inject
    BeanContext beanContext

    void "the view is a bean whose form posts to the login endpoint"() {
        expect:
        (beanContext.getBean(LoginView).getComponentAt(0) as LoginForm).action == "login"
    }
}
