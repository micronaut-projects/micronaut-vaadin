package io.micronaut.vaadin.docs.scopes

import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import io.micronaut.vaadin.browserless.MicronautBrowserlessTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

@MicronautTest
class WizardTest : MicronautBrowserlessTest() {

    @Test
    fun theStepsBelowTheLayoutShareTheWizard() {
        val wizard = navigate(StepOne::class.java).wizard
        wizard.name = "Micronaut"

        val two = navigate(StepTwo::class.java)

        assertSame(wizard, two.wizard)
        assertEquals("Micronaut", two.wizard.name)
    }
}
