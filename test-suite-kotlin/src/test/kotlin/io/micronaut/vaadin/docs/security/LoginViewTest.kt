package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.login.LoginForm
import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import jakarta.inject.Inject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@MicronautTest(startApplication = false)
class LoginViewTest {

    @Inject
    lateinit var beanContext: BeanContext

    @Test
    fun theViewIsABeanWhoseFormPostsToTheLoginEndpoint() {
        val view = beanContext.getBean(LoginView::class.java)

        assertEquals("login", (view.getComponentAt(0) as LoginForm).action)
    }
}
