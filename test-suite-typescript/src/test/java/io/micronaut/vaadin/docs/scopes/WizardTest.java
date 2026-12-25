package io.micronaut.vaadin.docs.scopes;

import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.MicronautBrowserlessTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

@MicronautTest
class WizardTest extends MicronautBrowserlessTest {

    @Test
    void theStepsBelowTheLayoutShareTheWizard() {
        WizardState wizard = navigate(StepOne.class).getWizard();
        wizard.setName("Micronaut");

        StepTwo two = navigate(StepTwo.class);

        assertSame(wizard, two.getWizard());
        assertEquals("Micronaut", two.getWizard().getName());
    }
}
