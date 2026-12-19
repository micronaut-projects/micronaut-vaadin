package io.micronaut.vaadin.servlet;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRegistration;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The startup fails when another servlet owns a mapping of the Vaadin servlet, rather than leave Vaadin unreachable:
 * the container then installs none of the patterns.
 */
class MappingConflictTest {

    @Test
    void aMappingOwnedByAnotherServletFailsTheStartup() {
        ServletRegistration registration = registration(Set.of("/ui/*"));
        ServletException e = assertThrows(ServletException.class,
            () -> VaadinServletInitializer.addMapping(registration, "/ui/*", "/VAADIN/*"));
        assertEquals("Cannot map the Vaadin servlet to /ui/*, /VAADIN/*: another servlet is mapped to /ui/*."
            + " Change vaadin.url-mapping, or the mapping of the other servlet", e.getMessage());
    }

    @Test
    void freeMappingsAreInstalled() {
        assertDoesNotThrow(() -> VaadinServletInitializer.addMapping(registration(Set.of()), "/ui/*", "/VAADIN/*"));
    }

    private static ServletRegistration registration(Set<String> conflicts) {
        return (ServletRegistration) Proxy.newProxyInstance(MappingConflictTest.class.getClassLoader(),
            new Class<?>[] {ServletRegistration.class}, (proxy, method, args) -> {
                if ("addMapping".equals(method.getName())) {
                    return conflicts;
                }
                throw new UnsupportedOperationException(method.getName());
            });
    }
}
