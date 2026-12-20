package io.micronaut.vaadin.docs.security;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import io.micronaut.context.BeanContext;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@MicronautTest(startApplication = false)
class AdminViewTest {

    @Inject
    BeanContext beanContext;

    @Test
    void theViewIsABeanThatGreetsTheUserAndOffersToLogOut() {
        AdminView view = beanContext.getBean(AdminView.class);

        // without a Vaadin request, nobody is signed in
        assertEquals("Admin area for nobody", ((Span) view.getComponentAt(0)).getText());
        assertEquals("Log out", ((Button) view.getComponentAt(1)).getText());
    }
}
