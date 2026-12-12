package io.micronaut.vaadin;

import com.vaadin.flow.internal.FrontendUtils;
import com.vaadin.flow.server.InitParameters;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The initialization parameters of Vaadin are listed, to read them from the configuration without reflection.
 */
class InitParametersTest {

    @Test
    void theListHasEveryParameterOfVaadin() throws IllegalAccessException {
        Set<String> constants = new HashSet<>();
        constants.add(FrontendUtils.PROJECT_BASEDIR);
        for (Field field : InitParameters.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) && Modifier.isPublic(modifiers) && field.getType() == String.class && !field.isSynthetic()) {
                constants.add((String) field.get(null));
            }
        }
        // a new Vaadin version adds parameters: add them to VaadinInitParameters.NAMES
        assertEquals(constants, Set.copyOf(VaadinInitParameters.NAMES));
    }
}
