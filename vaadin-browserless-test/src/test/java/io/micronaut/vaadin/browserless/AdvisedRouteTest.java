package io.micronaut.vaadin.browserless;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import io.micronaut.aop.Intercepted;
import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.app.AdvisedLayout;
import io.micronaut.vaadin.browserless.app.AdvisedLayoutDetails;
import io.micronaut.vaadin.browserless.app.AdvisedLayoutState;
import io.micronaut.vaadin.browserless.app.AdvisedView;
import io.micronaut.vaadin.startup.VaadinTypeIndex;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Advised {@code @Route} and {@code @Layout} beans are indexed by their declared classes and unwrap cleanly
 * on the first {@code @RouteScopeOwner} lookup after session deserialization.
 */
@MicronautTest
@Property(name = "spec.name", value = "AdvisedRouteTest")
class AdvisedRouteTest extends MicronautBrowserlessTest {

    @Test
    void advisedRouteResolvesByDeclaredClassAndOwnerLookupWorksAfterDeserialization() throws Exception {
        VaadinTypeIndex index = getApplicationContext().getBean(VaadinTypeIndex.class);
        assertTrue(index.getRoutes().contains(AdvisedView.class), index.getRoutes()::toString);
        assertTrue(index.getLayouts().contains(AdvisedLayout.class), index.getLayouts()::toString);

        AdvisedView view = navigate(AdvisedView.class);
        assertInstanceOf(Intercepted.class, view);
        assertEquals("advised:hello", view.greeting());

        UI ui = UI.getCurrent();
        AdvisedLayout layout = (AdvisedLayout) ui.getInternals().getActiveRouterTargetsChain().get(1);
        assertInstanceOf(Intercepted.class, layout);
        assertEquals("advised:layout", layout.layoutLabel());

        // Simulate session deserialization of VaadinRouteScope.Navigation without triggering a new navigation
        @SuppressWarnings("unchecked")
        Class<Object> navigationType = (Class<Object>) Class.forName("io.micronaut.vaadin.scope.VaadinRouteScope$Navigation");
        Object navigation = ComponentUtil.getData(ui, navigationType);
        assertNotNull(navigation);
        ComponentUtil.setData(ui, navigationType, roundTrip(navigation));

        // First lookup of a @RouteScopeOwner(AdvisedLayout.class) bean must succeed before the next navigation
        assertNotNull(getApplicationContext().getBean(AdvisedLayoutState.class));
        // a bean of the layout that nothing created yet is created on the restored chain, before the next navigation
        AdvisedLayoutDetails details = getApplicationContext().getBean(AdvisedLayoutDetails.class);
        assertNotNull(details);
        assertSame(details, getApplicationContext().getBean(AdvisedLayoutDetails.class));
    }

    private static Object roundTrip(Object value) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return in.readObject();
        }
    }
}
