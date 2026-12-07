package io.micronaut.vaadin.docs.scopes

import io.micronaut.test.extensions.junit5.annotation.MicronautTest
import io.micronaut.vaadin.browserless.MicronautBrowserlessTest
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertSame

@MicronautTest
class WizardTest extends MicronautBrowserlessTest {

    @Test
    void theStepsBelowTheLayoutShareTheWizard() {
        Wizard wizard = navigate(StepOne).wizard
        wizard.name = "Micronaut"

        StepTwo two = navigate(StepTwo)

        assertSame(wizard, two.wizard)
        assertEquals("Micronaut", two.wizard.name)
    }
}
