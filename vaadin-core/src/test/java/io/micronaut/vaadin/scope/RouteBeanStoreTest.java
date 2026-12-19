package io.micronaut.vaadin.scope;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import io.micronaut.aop.Intercepted;
import io.micronaut.context.scope.CreatedBean;
import io.micronaut.inject.BeanDefinition;
import io.micronaut.inject.BeanIdentifier;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The store of route-scoped beans, kept in the session.
 */
class RouteBeanStoreTest {

    @Test
    void aDeserializedStoreFollowsTheNextNavigation() throws Exception {
        VaadinRouteScope.RouteBeanStore store = new VaadinRouteScope.RouteBeanStore();
        store.enter(Set.of(String.class));

        VaadinRouteScope.RouteBeanStore restored = roundTrip(store);
        restored.enter(Set.of(Integer.class, Number.class));
        restored.navigated(Set.of(Integer.class, Number.class));
        assertTrue(restored.beans().isEmpty());
    }

    @Test
    void aDeserializedNavigationHasNoChain() throws Exception {
        VaadinRouteScope.Navigation restored = roundTrip(new VaadinRouteScope.Navigation());
        assertFalse(restored.isActive(Number.class));
    }

    @Test
    void aRestoredNavigationTakesTheChainOfItsUI() throws Exception {
        VaadinRouteScope.Navigation restored = roundTrip(new VaadinRouteScope.Navigation());
        restored.restoreChain(List.of(new Target(), new Layout()));
        assertTrue(restored.isActive(Target.class));
        assertTrue(restored.isActive(Layout.class));
        assertFalse(restored.isActive(Number.class));
    }

    @Test
    void aRestoredNavigationUnwrapsProxiedTargetAndLayouts() throws Exception {
        VaadinRouteScope.Navigation restored = roundTrip(new VaadinRouteScope.Navigation());
        restored.restoreChain(List.of(new ProxiedTarget(), new ProxiedLayout()));
        assertTrue(restored.isActive(Target.class));
        assertTrue(restored.isActive(Layout.class));
        assertFalse(restored.isActive(ProxiedTarget.class));
        assertFalse(restored.isActive(ProxiedLayout.class));
    }

    @Test
    void aRerouteBackGivesTheOwnerItsBeanAndDestroysTheOtherOnce() {
        VaadinRouteScope.RouteBeanStore store = new VaadinRouteScope.RouteBeanStore();
        BeanIdentifier id = BeanIdentifier.of("shared");
        store.enter(Set.of(String.class));
        Bean ofA = create(store, id, String.class);

        // navigating to the second view sets the first view's bean aside, and the second view creates its own
        store.enter(Set.of(Integer.class));
        assertTrue(store.beans().isEmpty());
        Bean ofB = create(store, id, Integer.class);

        // the second view reroutes back to the first
        store.enter(Set.of(String.class));
        assertSame(ofA, store.beans().get(id));
        assertEquals(0, ofA.closed);
        assertEquals(0, ofB.closed);

        store.navigated(Set.of(String.class));
        assertSame(ofA, store.beans().get(id));
        assertEquals(0, ofA.closed);
        assertEquals(1, ofB.closed);
        store.closeLeaving();
        assertEquals(1, ofB.closed);
    }

    @Test
    void theBeansOfARouteSurviveWhenItsComponentIsASubclassOfTheRegisteredClass() {
        VaadinRouteScope.RouteBeanStore store = new VaadinRouteScope.RouteBeanStore();
        VaadinRouteScope.Navigation navigation = new VaadinRouteScope.Navigation();
        // a custom instantiator creates an Integer for the route registered as Number, below the layout CharSequence
        navigation.enter(Number.class, List.of(CharSequence.class), store);
        Bean ofRoute = create(store, BeanIdentifier.of("route"), Number.class);
        Bean ofLayout = create(store, BeanIdentifier.of("layout"), CharSequence.class);
        Bean ofOther = create(store, BeanIdentifier.of("other"), Double.class);

        navigation.navigated(List.of(Integer.class, String.class), store);
        assertSame(ofRoute, store.beans().get(BeanIdentifier.of("route")));
        assertSame(ofLayout, store.beans().get(BeanIdentifier.of("layout")));
        assertEquals(0, ofRoute.closed);
        assertEquals(0, ofLayout.closed);
        // a registered class that is not in the chain still loses its beans
        assertEquals(1, ofOther.closed);
    }

    @Test
    void aSubclassOfALayoutThatExtendsAnotherLayoutOfTheChainKeepsTheBeansOfBoth() {
        VaadinRouteScope.RouteBeanStore store = new VaadinRouteScope.RouteBeanStore();
        VaadinRouteScope.Navigation navigation = new VaadinRouteScope.Navigation();
        navigation.enter(String.class, List.of(BaseLayout.class, AdminLayout.class), store);
        Bean ofBase = create(store, BeanIdentifier.of("base"), BaseLayout.class);
        Bean ofAdmin = create(store, BeanIdentifier.of("admin"), AdminLayout.class);

        // a custom instantiator creates the admin layout as a subclass, which is also an instance of the base layout
        navigation.navigated(List.of(String.class, BaseLayout.class, CustomAdminLayout.class), store);
        assertSame(ofBase, store.beans().get(BeanIdentifier.of("base")));
        assertSame(ofAdmin, store.beans().get(BeanIdentifier.of("admin")));
        assertEquals(0, ofBase.closed);
        assertEquals(0, ofAdmin.closed);
    }

    @Tag("x-target")
    private static class Target extends Component {
    }

    @Tag("x-layout")
    private static class Layout extends Component {
    }

    private static final class ProxiedTarget extends Target implements Intercepted {
    }

    private static final class ProxiedLayout extends Layout implements Intercepted {
    }

    private static Bean create(VaadinRouteScope.RouteBeanStore store, BeanIdentifier id, Class<?> owner) {
        Bean bean = new Bean(id);
        store.beans().put(id, bean);
        store.own(id, owner);
        return bean;
    }

    static <T> T roundTrip(T store) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(store);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            @SuppressWarnings("unchecked")
            T restored = (T) in.readObject();
            return restored;
        }
    }

    /**
     * A created bean that counts its destructions.
     */
    static final class Bean implements CreatedBean<Object> {

        private final BeanIdentifier id;
        int closed;

        Bean(BeanIdentifier id) {
            this.id = id;
        }

        @Override
        public BeanDefinition<Object> definition() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Object bean() {
            return this;
        }

        @Override
        public BeanIdentifier id() {
            return id;
        }

        @Override
        public void close() {
            closed++;
        }
    }

    /**
     * A layout that other layouts extend.
     */
    private static class BaseLayout {
    }

    /**
     * A layout below the base layout in the chain, that extends it.
     */
    private static class AdminLayout extends BaseLayout {
    }

    /**
     * The admin layout as a custom instantiator creates it.
     */
    private static final class CustomAdminLayout extends AdminLayout {
    }
}
