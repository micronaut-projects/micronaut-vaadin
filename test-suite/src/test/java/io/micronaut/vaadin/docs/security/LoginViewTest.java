package io.micronaut.vaadin.docs.security;

import com.vaadin.flow.component.login.LoginForm;
import io.micronaut.context.BeanContext;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@MicronautTest(startApplication = false)
class LoginViewTest {

    @Inject
    BeanContext beanContext;

    @Test
    void theViewIsABeanWhoseFormPostsToTheLoginEndpoint() {
        LoginView view = beanContext.getBean(LoginView.class);

        assertEquals("login", ((LoginForm) view.getComponentAt(0)).getAction());
    }
}
