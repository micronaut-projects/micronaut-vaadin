package io.micronaut.vaadin.processor;

import com.vaadin.base.devserver.startup.DevModeStartupListener;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouteAlias;
import com.vaadin.flow.router.RouterLayout;
import com.vaadin.flow.server.startup.ErrorNavigationTargetInitializer;
import com.vaadin.flow.server.startup.RouteRegistryInitializer;
import com.vaadin.flow.server.startup.VaadinAppShellInitializer;
import com.vaadin.flow.server.startup.WebComponentConfigurationRegistryInitializer;
import jakarta.servlet.annotation.HandlesTypes;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The processor names the types of Vaadin, which are not on its classpath: the names are those of the types that the
 * Vaadin version in use handles.
 */
class VaadinTypeNamesTest {

    @Test
    void theRoutesAreThoseOfVaadin() {
        assertEquals(names(RouteRegistryInitializer.class, type -> true),
            Set.of(VaadinTypeNames.ROUTE, VaadinTypeNames.ROUTE_ALIAS, VaadinTypeNames.LAYOUT));
        assertEquals(Set.of(Route.class.getName(), RouteAlias.class.getName(), Layout.class.getName()),
            Set.of(VaadinTypeNames.ROUTE, VaadinTypeNames.ROUTE_ALIAS, VaadinTypeNames.LAYOUT));
        assertEquals(RouteAlias.Container.class.getName(), VaadinTypeNames.ROUTE_ALIASES);
    }

    @Test
    void theAnnotationsOfTheShellAreThoseOfVaadin() {
        // allowed on other classes too
        Set<Class<?>> elsewhere = Set.of(PageTitle.class, StyleSheet.class, StyleSheet.Container.class);
        assertEquals(names(VaadinAppShellInitializer.class, type -> type.isAnnotation() && !elsewhere.contains(type)),
            Set.copyOf(VaadinTypeNames.SHELL_ANNOTATIONS));
    }

    @Test
    void theInstantiatedInterfacesAreThoseOfVaadin() {
        Set<String> names = Stream.of(ErrorNavigationTargetInitializer.class, VaadinAppShellInitializer.class,
                WebComponentConfigurationRegistryInitializer.class)
            .flatMap(initializer -> names(initializer, type -> !type.isAnnotation()).stream())
            .collect(Collectors.toSet());
        // found through the views that name them, rather than by scanning
        names.add(RouterLayout.class.getName());
        assertEquals(names, Set.copyOf(VaadinTypeNames.INSTANTIATED_INTERFACES));
    }

    @Test
    void theTypesOfDevelopmentModeAreThoseOfVaadin() {
        assertEquals(names(DevModeStartupListener.class, type -> !type.isAnnotation()), Set.copyOf(VaadinTypeNames.DEVELOPMENT_SUPERTYPES));
        assertEquals(names(DevModeStartupListener.class, Class::isAnnotation), Set.copyOf(VaadinTypeNames.DEVELOPMENT_ANNOTATIONS));
    }

    private static Set<String> names(Class<?> initializer, Predicate<Class<?>> filter) {
        return Stream.of(initializer.getAnnotation(HandlesTypes.class).value())
            .filter(filter)
            .map(Class::getName)
            .collect(Collectors.toSet());
    }
}
