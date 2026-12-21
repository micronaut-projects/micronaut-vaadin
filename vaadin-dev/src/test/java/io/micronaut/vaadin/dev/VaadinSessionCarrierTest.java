package io.micronaut.vaadin.dev;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micronaut.context.BeanContext;
import io.micronaut.context.event.ApplicationEventPublisher;
import com.vaadin.flow.server.VaadinSession;
import io.micronaut.session.InMemorySession;
import io.micronaut.session.InMemorySessionStore;
import io.micronaut.session.SessionConfiguration;
import io.micronaut.session.event.SessionCreatedEvent;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The sessions that the carrier captures in one generation and restores in the next.
 */
class VaadinSessionCarrierTest {

    private final BeanContext beanContext = BeanContext.build();
    private final CarriedSessions carried = new CarriedSessions();

    @Test
    void anObjectSharedByTwoAttributesIsOneObjectAfterTheRestart() {
        Generation stopping = new Generation();
        InMemorySession session = stopping.newSession();
        List<String> shared = new ArrayList<>(List.of("a"));
        session.put("first", shared);
        session.put("second", shared);
        stopping.add(session);

        carried.hold(stopping.carrier.capture());
        Generation next = new Generation();

        InMemorySession restored = next.find(session.getId()).orElseThrow();
        List<String> first = list(restored, "first");
        List<String> second = list(restored, "second");
        assertSame(first, second);
        first.add("b");
        assertEquals(List.of("a", "b"), second);
    }

    @Test
    void onlyTheSessionsTheStoreStillHoldsAreCarriedOver() {
        Generation stopping = new Generation();
        InMemorySession kept = stopping.newSession();
        kept.put("name", "kept");
        stopping.add(kept);
        InMemorySession deleted = stopping.newSession();
        deleted.put("name", "deleted");
        stopping.add(deleted);
        // the store lets the session go before the carrier hears of it
        stopping.store.deleteSession(deleted.getId()).join();

        carried.hold(stopping.carrier.capture());
        Generation next = new Generation();

        assertTrue(next.find(kept.getId()).isPresent());
        assertTrue(next.find(deleted.getId()).isEmpty());
    }

    @Test
    void anAttributeThatCannotBeSerializedIsLeftBehindAlone() {
        Generation stopping = new Generation();
        InMemorySession session = stopping.newSession();
        session.put("kept", "value");
        session.put("dropped", new Object());
        session.put("failing", new FailingOnWrite());
        stopping.add(session);

        carried.hold(stopping.carrier.capture());
        Generation next = new Generation();

        InMemorySession restored = next.find(session.getId()).orElseThrow();
        assertEquals(Optional.of("value"), restored.get("kept", String.class));
        assertFalse(restored.contains("dropped"));
        assertFalse(restored.contains("failing"));
    }

    @Test
    void aRestoredSessionTimesOutAtItsOriginalDeadline() throws InterruptedException {
        Generation stopping = new Generation();
        InMemorySession session = stopping.newSession();
        session.setMaxInactiveInterval(Duration.ofSeconds(10));
        stopping.add(session);
        // the browser's last request was eight seconds ago: two seconds are left
        Instant lastAccessed = Instant.now().minus(Duration.ofSeconds(8));
        session.setLastAccessedTime(lastAccessed);

        List<CarriedSessions.SerializedSession> captured = stopping.carrier.capture();
        assertEquals(1, captured.size());
        assertEquals(lastAccessed, captured.get(0).lastAccessedTime());
        assertEquals(Duration.ofSeconds(10), captured.get(0).maxInactive());
        // two independent restores of the same sessions: a lookup in one cannot refresh the other
        carried.hold(captured);
        Generation looked = new Generation();
        carried.hold(captured);
        Generation untouched = new Generation();
        // the session is restored with the time it has left
        assertTrue(looked.find(session.getId()).isPresent());
        Thread.sleep(3000);
        // a restart that extended the deadline would keep the session for another ten seconds
        assertTrue(untouched.find(session.getId()).isEmpty());
    }

    @Test
    void aSessionWhoseDeadlinePassesDuringTheRestartStaysExpired() throws InterruptedException {
        Generation stopping = new Generation();
        InMemorySession session = stopping.newSession();
        session.setMaxInactiveInterval(Duration.ofSeconds(2));
        session.put("name", "value");
        stopping.add(session);

        List<CarriedSessions.SerializedSession> captured = stopping.carrier.capture();
        assertEquals(1, captured.size(), "the session is live when it is captured");
        carried.hold(captured);
        // the application restarts for longer than the session may stay inactive
        Thread.sleep(2500);
        Generation next = new Generation();

        assertTrue(next.find(session.getId()).isEmpty());
    }

    @Test
    void aSessionThatFailsToSerializeDoesNotLoseTheOthers() {
        Generation stopping = new Generation();
        InMemorySession healthy = stopping.newSession();
        healthy.put("name", "value");
        stopping.add(healthy);
        BrokenSession failing = new BrokenSession();
        stopping.add(failing);

        carried.hold(stopping.carrier.capture());
        Generation next = new Generation();

        InMemorySession restored = next.find(healthy.getId()).orElseThrow();
        assertEquals(Optional.of("value"), restored.get("name", String.class));
        assertTrue(next.find(failing.getId()).isEmpty());
    }

    @Test
    void aLockTimeoutAfterAnotherLockReleasesItAndSkipsOnlyThatSession() {
        Generation stopping = new Generation();
        InMemorySession healthy = stopping.newSession();
        healthy.put("name", "value");
        stopping.add(healthy);
        // whichever Vaadin session the carrier locks first is locked, and the second times out
        AtomicInteger attempts = new AtomicInteger();
        FirstAttemptLock one = new FirstAttemptLock(attempts);
        FirstAttemptLock two = new FirstAttemptLock(attempts);
        InMemorySession locked = stopping.newSession();
        locked.put("a", new LockedVaadinSession(one));
        locked.put("b", new LockedVaadinSession(two));
        stopping.add(locked);

        carried.hold(stopping.carrier.capture());
        Generation next = new Generation();

        assertEquals(2, attempts.get(), "the first Vaadin session is locked before the second times out");
        assertEquals(1, one.acquisitions + two.acquisitions);
        assertFalse(one.isLocked() || two.isLocked(), "the lock taken before the timeout is released");
        assertTrue(next.find(locked.getId()).isEmpty());
        InMemorySession restored = next.find(healthy.getId()).orElseThrow();
        assertEquals(Optional.of("value"), restored.get("name", String.class));
    }

    @Test
    void theCarryOverLogsCountsAndExceptionTypesOnly() {
        Logger logger = (Logger) LoggerFactory.getLogger(VaadinSessionCarrier.class);
        Level level = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            Generation stopping = new Generation();
            InMemorySession withFailingAttribute = stopping.newSession();
            withFailingAttribute.put("kept", "value");
            withFailingAttribute.put("failing", new FailingOnWrite());
            stopping.add(withFailingAttribute);
            BrokenSession failing = new BrokenSession();
            stopping.add(failing);

            List<CarriedSessions.SerializedSession> captured = new ArrayList<>(stopping.carrier.capture());
            String unreadableId = UUID.randomUUID().toString();
            captured.add(new CarriedSessions.SerializedSession(unreadableId, Instant.now(), Instant.now(),
                Duration.ofMinutes(30), new byte[] {1, 2, 3}));
            carried.hold(captured);
            new Generation();

            List<String> ids = List.of(withFailingAttribute.getId(), failing.getId(), unreadableId);
            assertFalse(appender.list.isEmpty());
            for (ILoggingEvent event : appender.list) {
                String message = event.getFormattedMessage();
                for (String id : ids) {
                    assertFalse(message.contains(id), message);
                }
                assertFalse(message.contains("cannot write"), message);
                assertFalse(message.contains("broken"), message);
                assertNull(event.getThrowableProxy(), message);
            }
            assertTrue(appender.list.stream().anyMatch(e -> e.getLevel() == Level.INFO
                && e.getFormattedMessage().startsWith("Captured 1 session(s) over the restart, 1 not carried over")));
            assertTrue(appender.list.stream().anyMatch(e -> e.getLevel() == Level.INFO
                && e.getFormattedMessage().startsWith("Restored 1 session(s) over the restart, 1 not carried over")));
            assertTrue(appender.list.stream().anyMatch(e -> e.getLevel() == Level.DEBUG
                && e.getFormattedMessage().contains("failing") && e.getFormattedMessage().contains(IllegalStateException.class.getName())));
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(level);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> list(InMemorySession session, String name) {
        return (List<String>) session.get(name).orElseThrow();
    }

    /**
     * One generation of the development runtime: its own session store and carrier, over the carried sessions.
     */
    private final class Generation {

        private final InMemorySessionStore store = new InMemorySessionStore(
            () -> UUID.randomUUID().toString(),
            new SessionConfiguration(),
            ApplicationEventPublisher.noOp(),
            ApplicationEventPublisher.noOp(),
            ApplicationEventPublisher.noOp(),
            ApplicationEventPublisher.noOp());
        private final VaadinSessionCarrier carrier = new VaadinSessionCarrier(beanContext, store, carried);

        InMemorySession newSession() {
            return store.newSession();
        }

        void add(InMemorySession session) {
            store.save(session).join();
            carrier.onApplicationEvent(new SessionCreatedEvent(session));
        }

        Optional<InMemorySession> find(String id) {
            return store.findSession(id).join();
        }
    }

    /**
     * A session that throws an unchecked exception while it is captured.
     */
    private static final class BrokenSession extends InMemorySession {

        BrokenSession() {
            super(UUID.randomUUID().toString(), Duration.ofMinutes(30));
        }

        @Override
        public Set<String> names() {
            throw new IllegalStateException("broken");
        }
    }

    /**
     * A Vaadin session with the given lock.
     */
    private static final class LockedVaadinSession extends VaadinSession {

        @Serial
        private static final long serialVersionUID = 1L;

        private final transient Lock lock;

        LockedVaadinSession(Lock lock) {
            super(null);
            this.lock = lock;
        }

        @Override
        public Lock getLockInstance() {
            return lock;
        }
    }

    /**
     * A lock of a group whose timed acquisitions share their attempts: the first attempt of the group takes the
     * lock, and every later attempt times out.
     */
    private static final class FirstAttemptLock extends ReentrantLock {

        @Serial
        private static final long serialVersionUID = 1L;

        private final transient AtomicInteger attempts;
        private int acquisitions;

        FirstAttemptLock(AtomicInteger attempts) {
            this.attempts = attempts;
        }

        @Override
        public boolean tryLock(long timeout, TimeUnit unit) throws InterruptedException {
            if (attempts.getAndIncrement() > 0) {
                return false;
            }
            boolean taken = super.tryLock(timeout, unit);
            if (taken) {
                acquisitions++;
            }
            return taken;
        }
    }

    /**
     * An application object whose writeObject throws an unchecked exception.
     */
    private static final class FailingOnWrite implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        @Serial
        private void writeObject(ObjectOutputStream out) throws IOException {
            throw new IllegalStateException("cannot write");
        }
    }
}
