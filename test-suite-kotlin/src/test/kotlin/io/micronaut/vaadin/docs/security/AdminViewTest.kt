package io.micronaut.vaadin.docs.security

import com.vaadin.flow.component.button.Button
import com.vaadin.flow.component.html.Span
import io.micronaut.context.BeanContext
import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import jakarta.inject.Inject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@MicronautTest(startApplication = false)
class AdminViewTest {

    @Inject
    lateinit var beanContext: BeanContext

    @Test
    fun theViewIsABeanThatGreetsTheUserAndOffersToLogOut() {
        val view = beanContext.getBean(AdminView::class.java)

        // without a Vaadin request, nobody is signed in
        assertEquals("Admin area for nobody", (view.getComponentAt(0) as Span).text)
        assertEquals("Log out", (view.getComponentAt(1) as Button).text)
    }
}
