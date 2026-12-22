package io.micronaut.vaadin.startup;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouteAlias;
import com.vaadin.flow.server.startup.AnnotationValidator;
import com.vaadin.flow.server.startup.ErrorNavigationTargetInitializer;
import com.vaadin.flow.server.startup.LookupServletContainerInitializer;
import com.vaadin.flow.server.startup.RouteRegistryInitializer;
import com.vaadin.flow.server.startup.VaadinAppShellInitializer;
import com.vaadin.flow.server.startup.WebComponentConfigurationRegistryInitializer;
import com.vaadin.flow.server.startup.WebComponentExporterAwareValidator;
import jakarta.servlet.ServletContainerInitializer;
import jakarta.servlet.annotation.HandlesTypes;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.util.HashSet;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The types that the index finds are those that a servlet container scans the classpath for. When a new Vaadin version
 * handles others, these tests fail: add them to {@link VaadinTypeIndex}, and to the processor.
 */
class HandledTypesTest {

    @Test
    void theIndexFindsTheAnnotationsOfTheShell() {
        Set<Class<? extends Annotation>> annotations = new HashSet<>(VaadinAppShellInitializer.getValidAnnotations());
        // as in Vaadin's AppShellRegistry, these are not misplaced on another class
        annotations.remove(PageTitle.class);
        annotations.remove(StyleSheet.class);
        annotations.remove(StyleSheet.Container.class);
        assertEquals(annotations, Set.copyOf(VaadinTypeIndex.SHELL_ANNOTATIONS));
    }

    @Test
    void theIndexFindsTheTypesThatVaadinInstantiates() {
        Set<Class<?>> types = Stream.of(ErrorNavigationTargetInitializer.class, VaadinAppShellInitializer.class,
                WebComponentConfigurationRegistryInitializer.class)
            .flatMap(HandledTypesTest::handledTypes)
            .filter(type -> !type.isAnnotation())
            .collect(Collectors.toSet());
        assertEquals(types, Set.copyOf(VaadinTypeIndex.INSTANTIATED_TYPES));
    }

    @Test
    void theIndexFindsTheRoutes() {
        assertEquals(Set.of(Route.class, RouteAlias.class, Layout.class),
            handledTypes(RouteRegistryInitializer.class).collect(Collectors.toSet()));
    }

    @Test
    void everyInitializerOfVaadinRunsAtStartup() {
        Set<Class<?>> initializers = ServiceLoader.load(ServletContainerInitializer.class).stream()
            .map(ServiceLoader.Provider::type)
            .filter(type -> type.getName().startsWith("com.vaadin.flow.server.startup."))
            .collect(Collectors.toSet());
        // those of VaadinStartup
        assertEquals(Set.of(LookupServletContainerInitializer.class, RouteRegistryInitializer.class,
            ErrorNavigationTargetInitializer.class, VaadinAppShellInitializer.class,
            WebComponentConfigurationRegistryInitializer.class, AnnotationValidator.class,
            WebComponentExporterAwareValidator.class), initializers);
    }

    private static Stream<Class<?>> handledTypes(Class<? extends ServletContainerInitializer> initializer) {
        return Stream.of(initializer.getAnnotation(HandlesTypes.class).value());
    }
}
