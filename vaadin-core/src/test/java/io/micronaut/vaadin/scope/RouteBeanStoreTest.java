package io.micronaut.vaadin.scope;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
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

    private static <T> T roundTrip(T store) throws IOException, ClassNotFoundException {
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
}
