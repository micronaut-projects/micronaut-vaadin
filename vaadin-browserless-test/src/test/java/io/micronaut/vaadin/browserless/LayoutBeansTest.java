package io.micronaut.vaadin.browserless;

import com.vaadin.flow.component.UI;
import io.micronaut.context.ApplicationContext;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.app.GreetingService;
import io.micronaut.vaadin.browserless.app.InheritingLayout;
import io.micronaut.vaadin.browserless.app.InjectedLayout;
import io.micronaut.vaadin.browserless.app.NestedView;
import io.micronaut.vaadin.browserless.app.OtherView;
import io.micronaut.vaadin.browserless.app.ScopedLayout;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Layouts that are beans of their own, for their scope or for what is injected into them, have the one definition and
 * serve the views below them.
 */
@MicronautTest
class LayoutBeansTest extends MicronautBrowserlessTest {

    @Inject
    ApplicationContext context;

    @Test
    void aViewIsShownBelowLayoutsThatAreBeans() {
        assertEquals(1, context.getBeanDefinitions(ScopedLayout.class).size());
        assertEquals(1, context.getBeanDefinitions(InjectedLayout.class).size());
        assertEquals(1, context.getBeanDefinitions(InheritingLayout.class).size());

        navigate(NestedView.class);
        assertSame(context.getBean(GreetingService.class), layout(InjectedLayout.class).getGreetingService());
        assertSame(context.getBean(GreetingService.class), layout(InheritingLayout.class).getInherited());
        ScopedLayout scoped = layout(ScopedLayout.class);
        assertSame(scoped, context.getBean(ScopedLayout.class));

        // the layout lives as long as the UI
        navigate(OtherView.class);
        navigate(NestedView.class);
        assertSame(scoped, layout(ScopedLayout.class));
    }

    private static <T> T layout(Class<T> type) {
        return UI.getCurrent().getInternals().getActiveRouterTargetsChain().stream()
            .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }
}
