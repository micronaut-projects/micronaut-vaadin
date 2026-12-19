package io.micronaut.vaadin.netty;

import io.micronaut.session.Session;
import io.micronaut.vaadin.MicronautVaadinServlet;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The session of the servlet facade, a view of a session of Micronaut.
 */
class NettyHttpSessionTest {

    @Test
    void attributesAndLifetimeAreThoseOfTheMicronautSession() {
        TestSessionStore store = new TestSessionStore();
        Session micronaut = store.newSession();
        NettyServletContext context = new NettyServletContext(getClass().getClassLoader(),
            new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
        HttpSession session = new NettyHttpSession(micronaut, store, context);

        assertEquals(micronaut.getId(), session.getId());
        assertTrue(session.getCreationTime() > 0);
        assertTrue(session.getLastAccessedTime() > 0);
        assertEquals(context, session.getServletContext());
        session.setMaxInactiveInterval(60);
        assertEquals(60, session.getMaxInactiveInterval());

        session.setAttribute("one", 1);
        assertEquals(1, session.getAttribute("one"));
        assertTrue(Collections.list(session.getAttributeNames()).contains("one"));
        session.setAttribute("one", null);
        assertNull(session.getAttribute("one"));
        session.setAttribute("two", 2);
        session.removeAttribute("two");
        assertNull(session.getAttribute("two"));

        session.isNew();
        store.save(micronaut);
        session.invalidate();
        assertFalse(store.sessions.containsKey(micronaut.getId()));
    }

    @Test
    void boundAttributesAreToldOnceWhenTheyLeaveTheSession() {
        TestSessionStore store = new TestSessionStore();
        Session micronaut = store.newSession();
        NettyServletContext context = new NettyServletContext(getClass().getClassLoader(),
            new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
        AtomicBoolean forgotten = new AtomicBoolean();
        HttpSession session = new NettyHttpSession(micronaut, store, context, () -> forgotten.set(true));
        Listener replaced = new Listener();
        Listener removed = new Listener();
        Listener kept = new Listener();

        session.setAttribute("a", replaced);
        session.setAttribute("a", replaced);
        assertEquals(List.of("bound"), replaced.events);
        session.setAttribute("a", kept);
        assertEquals(List.of("bound", "unbound"), replaced.events);
        session.setAttribute("b", removed);
        session.removeAttribute("b");
        assertEquals(List.of("bound", "unbound"), removed.events);

        store.save(micronaut);
        session.invalidate();
        assertTrue(forgotten.get());
        assertEquals(List.of("bound", "unbound"), kept.events);
        assertThrows(IllegalStateException.class, () -> session.getAttribute("a"));
        // the store then tells that it deleted the session: its attributes were already unbound
        NettyHttpSession.destroyed(micronaut, store, context);
        assertEquals(List.of("bound", "unbound"), kept.events);
    }

    @Test
    void boundAttributesAreToldWhenTheSessionExpires() {
        TestSessionStore store = new TestSessionStore();
        Session micronaut = store.newSession();
        NettyServletContext context = new NettyServletContext(getClass().getClassLoader(),
            new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
        Listener listener = new Listener();
        new NettyHttpSession(micronaut, store, context).setAttribute("a", listener);

        NettyHttpSession.destroyed(micronaut, store, context);
        NettyHttpSession.destroyed(micronaut, store, context);
        assertEquals(List.of("bound", "unbound"), listener.events);
    }

    @Test
    void aFailingListenerDoesNotKeepTheOthersFromBeingUnbound() {
        TestSessionStore store = new TestSessionStore();
        Session micronaut = store.newSession();
        NettyServletContext context = new NettyServletContext(getClass().getClassLoader(),
            new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
        HttpSession session = new NettyHttpSession(micronaut, store, context);
        Listener listener = new Listener();
        session.setAttribute("a", failing("first"));
        session.setAttribute("b", listener);
        session.setAttribute("c", failing("second"));

        IllegalStateException failure = assertThrows(IllegalStateException.class, session::invalidate);
        assertEquals(List.of("bound", "unbound"), listener.events);
        assertEquals(1, failure.getSuppressed().length);
        assertEquals(Set.of("first", "second"), Set.of(failure.getMessage(), failure.getSuppressed()[0].getMessage()));
        // the session is torn down once all the same
        assertThrows(IllegalStateException.class, () -> session.getAttribute("b"));
        NettyHttpSession.destroyed(micronaut, store, context);
        assertEquals(List.of("bound", "unbound"), listener.events);
    }

    @Test
    void listenersThrowingTheSameExceptionDoNotKeepTheOthersFromBeingUnbound() {
        TestSessionStore store = new TestSessionStore();
        Session micronaut = store.newSession();
        NettyServletContext context = new NettyServletContext(getClass().getClassLoader(),
            new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/*")));
        HttpSession session = new NettyHttpSession(micronaut, store, context);
        IllegalStateException shared = new IllegalStateException("shared");
        Listener listener = new Listener();
        session.setAttribute("a", throwing(shared));
        session.setAttribute("b", throwing(shared));
        session.setAttribute("c", listener);
        session.setAttribute("d", throwing(shared));

        IllegalStateException failure = assertThrows(IllegalStateException.class, session::invalidate);
        assertSame(shared, failure);
        assertEquals(0, failure.getSuppressed().length);
        assertEquals(List.of("bound", "unbound"), listener.events);
    }

    private static HttpSessionBindingListener failing(String message) {
        return throwing(new IllegalStateException(message));
    }

    private static HttpSessionBindingListener throwing(RuntimeException failure) {
        return new HttpSessionBindingListener() {
            @Override
            public void valueUnbound(HttpSessionBindingEvent event) {
                throw failure;
            }
        };
    }

    private static final class Listener implements HttpSessionBindingListener {
        private final List<String> events = new ArrayList<>();

        @Override
        public void valueBound(HttpSessionBindingEvent event) {
            events.add("bound");
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            // the session can still be read while its attributes are unbound
            event.getSession().getAttributeNames();
            events.add("unbound");
        }
    }
}
