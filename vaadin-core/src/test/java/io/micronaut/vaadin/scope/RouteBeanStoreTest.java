package io.micronaut.vaadin.scope;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The store of route-scoped beans, kept in the session.
 */
class RouteBeanStoreTest {

    @Test
    void aDeserializedStoreFollowsTheNextNavigation() throws Exception {
        VaadinRouteScope.RouteBeanStore store = new VaadinRouteScope.RouteBeanStore();
        store.enter(String.class, List.of());

        VaadinRouteScope.RouteBeanStore restored = roundTrip(store);
        restored.enter(Integer.class, List.of(Number.class));
        assertTrue(restored.isActive(Number.class));
        restored.navigated(Set.of(Integer.class, Number.class));
        assertTrue(restored.beans().isEmpty());
    }

    private static VaadinRouteScope.RouteBeanStore roundTrip(VaadinRouteScope.RouteBeanStore store) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(store);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (VaadinRouteScope.RouteBeanStore) in.readObject();
        }
    }
}
