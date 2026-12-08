package io.micronaut.vaadin.scope;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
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

    @Tag("x-target")
    private static final class Target extends Component {
    }

    @Tag("x-layout")
    private static final class Layout extends Component {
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
}
