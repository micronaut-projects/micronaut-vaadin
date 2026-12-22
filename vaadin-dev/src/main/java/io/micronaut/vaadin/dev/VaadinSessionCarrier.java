/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.vaadin.dev;

import com.vaadin.flow.server.VaadinSession;
import io.micronaut.context.BeanContext;
import io.micronaut.context.WatchableBeanContext;
import io.micronaut.context.annotation.Context;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.env.DevelopmentActive;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.context.reload.ClassChangeEvent;
import io.micronaut.context.reload.ReloadStrategy;
import io.micronaut.core.annotation.Internal;
import io.micronaut.core.util.StringUtils;
import io.micronaut.session.InMemorySession;
import io.micronaut.session.InMemorySessionStore;
import io.micronaut.session.Session;
import io.micronaut.session.event.AbstractSessionEvent;
import io.micronaut.session.event.SessionCreatedEvent;
import io.micronaut.session.event.SessionDeletedEvent;
import io.micronaut.session.event.SessionDestroyedEvent;
import io.micronaut.session.event.SessionExpiredEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

/**
 * Carries the HTTP sessions of the Netty runtime, Vaadin's sessions with them, over a restart of the
 * development runtime, when Vaadin's own development mode session serialization is enabled with
 * {@code vaadin.devmode.session-serialization.enabled}:
 * <ul>
 *     <li>the stopping generation serializes the attributes of every session, the {@code VaadinSession}
 *     under its lock;</li>
 *     <li>the next generation reads them with its own classes, and stores the sessions under their ids, so
 *     that the browser keeps its session, and Vaadin its UIs.</li>
 * </ul>
 * A session whose state is not serializable, such as a view that holds a bean, is not carried over: the
 * browser then reloads the page.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Context
@DevelopmentActive
@Requires(property = VaadinSessionCarrier.ENABLED, value = StringUtils.TRUE)
@Requires(beans = InMemorySessionStore.class)
@Internal
final class VaadinSessionCarrier implements ApplicationEventListener<AbstractSessionEvent> {

    /**
     * Vaadin's development mode session serialization, which the carrier follows.
     */
    static final String ENABLED = "vaadin.devmode.session-serialization.enabled";

    private static final Logger LOG = LoggerFactory.getLogger(VaadinSessionCarrier.class);

    private final InMemorySessionStore sessionStore;
    private final CarriedSessions carried;
    private final ClassLoader classLoader;
    /**
     * The live sessions. The carrier reads them directly: a lookup in the store counts as an access, and would
     * move the inactivity deadline of every session to the restart.
     */
    private final Map<String, InMemorySession> sessions = new ConcurrentHashMap<>();

    VaadinSessionCarrier(BeanContext beanContext, InMemorySessionStore sessionStore, CarriedSessions carried) {
        this.sessionStore = sessionStore;
        this.carried = carried;
        this.classLoader = beanContext.getClassLoader();
        restore();
        if (beanContext instanceof WatchableBeanContext watchable) {
            watchable.classChanges().watch(this::classesChanged);
        }
    }

    @Override
    public void onApplicationEvent(AbstractSessionEvent event) {
        String id = event.getSource().getId();
        if (event instanceof SessionCreatedEvent && event.getSource() instanceof InMemorySession session) {
            sessions.put(id, session);
        } else if (event instanceof SessionDeletedEvent || event instanceof SessionExpiredEvent || event instanceof SessionDestroyedEvent) {
            sessions.remove(id);
        }
    }

    /**
     * @param change Classes the development runtime changed
     */
    void classesChanged(ClassChangeEvent change) {
        if (change.strategy() == ReloadStrategy.RESTART) {
            // the event reaches the stopping generation: its sessions go to the next one
            carried.hold(capture());
        }
    }

    /**
     * @return The live sessions, serialized; a session that cannot be serialized is left out alone
     */
    List<CarriedSessions.SerializedSession> capture() {
        List<CarriedSessions.SerializedSession> captured = new ArrayList<>();
        int skipped = 0;
        for (Map.Entry<String, InMemorySession> entry : sessions.entrySet()) {
            String id = entry.getKey();
            try {
                InMemorySession session = entry.getValue();
                // read before the store is asked: its lookup counts as an access
                Instant lastAccessed = session.getLastAccessedTime();
                if (session.isExpired() || !heldByStore(id, session)) {
                    continue;
                }
                captured.add(new CarriedSessions.SerializedSession(id, session.getCreationTime(),
                    lastAccessed, session.getMaxInactiveInterval(), serialize(session)));
            } catch (IOException | LockTimeoutException | RuntimeException e) {
                // an application's writeObject may throw anything: only this session is left behind
                skipped++;
                LOG.debug("A session is not carried over the restart: {}", e.getClass().getName());
            }
        }
        logSummary("Captured", captured.size(), skipped);
        return captured;
    }

    /**
     * Whether the store still holds this very session: the events of its removals may arrive after the store
     * let it go. The lookup moves the inactivity deadline, which does not matter in the stopping generation.
     */
    private boolean heldByStore(String id, InMemorySession session) {
        return sessionStore.findSession(id).join().filter(held -> held == session).isPresent();
    }

    /**
     * Serializes the attributes of a session in one stream, so that an object shared by two attributes is
     * still one object after the restart. When the attributes cannot be written together, each is written on
     * its own, and one that cannot be written is left out of the stream, alone.
     */
    private static byte[] serialize(Session session) throws IOException, LockTimeoutException {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String name : session.names()) {
            Object value = session.get(name).orElse(null);
            if (value != null) {
                values.put(name, value);
            }
        }
        List<Lock> locks = lockVaadinSessions(values.values());
        try {
            try {
                return writeBytes(values);
            } catch (IOException | RuntimeException e) {
                LOG.debug("The attributes of a session are not serializable together: {}", e.getClass().getName());
            }
            Map<String, Object> attributes = new LinkedHashMap<>();
            for (Map.Entry<String, Object> attribute : values.entrySet()) {
                String name = attribute.getKey();
                try {
                    writeBytes(attribute.getValue());
                    attributes.put(name, attribute.getValue());
                } catch (IOException | RuntimeException e) {
                    LOG.debug("The attribute {} is not carried over the restart, as it is not serializable: {}", name, e.getClass().getName());
                }
            }
            return writeBytes(attributes);
        } finally {
            for (int i = locks.size() - 1; i >= 0; i--) {
                locks.get(i).unlock();
            }
        }
    }

    /**
     * Locks every {@code VaadinSession} among the attributes, for as long as the session is serialized.
     */
    private static List<Lock> lockVaadinSessions(Collection<Object> values) throws LockTimeoutException {
        List<Lock> locks = new ArrayList<>();
        boolean locked = false;
        try {
            for (Object value : values) {
                if (value instanceof VaadinSession vaadinSession) {
                    Lock lock = vaadinSession.getLockInstance();
                    try {
                        if (!lock.tryLock(5, TimeUnit.SECONDS)) {
                            LOG.warn("Timed out waiting for VaadinSession lock; skipping session carry-over");
                            throw new LockTimeoutException();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        LOG.warn("Interrupted waiting for VaadinSession lock; skipping session carry-over");
                        throw new LockTimeoutException();
                    }
                    locks.add(lock);
                }
            }
            locked = true;
            return locks;
        } finally {
            if (!locked) {
                for (int i = locks.size() - 1; i >= 0; i--) {
                    locks.get(i).unlock();
                }
            }
        }
    }

    private static byte[] writeBytes(Object value) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        return bytes.toByteArray();
    }

    private void restore() {
        int restored = 0;
        int skipped = 0;
        for (CarriedSessions.SerializedSession serialized : carried.take()) {
            try {
                CarriedSession session = new CarriedSession(serialized.id(), serialized.creationTime(), serialized.maxInactive());
                session.setLastAccessedTime(serialized.lastAccessedTime());
                if (session.isExpired()) {
                    // the session's deadline passed while the application restarted
                    continue;
                }
                Map<?, ?> attributes = (Map<?, ?>) deserialize(serialized.attributes());
                for (Map.Entry<?, ?> attribute : attributes.entrySet()) {
                    session.put((String) attribute.getKey(), attribute.getValue());
                }
                save(session, serialized);
                sessions.put(session.getId(), session);
                restored++;
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                skipped++;
                LOG.debug("A session is not carried over the restart, as the new classes cannot read it: {}", e.getClass().getName());
            }
        }
        logSummary("Restored", restored, skipped);
    }

    /**
     * Logs how many sessions are carried over the restart, and how many are not.
     */
    private static void logSummary(String action, int carriedOver, int skipped) {
        if (skipped > 0) {
            LOG.info("{} {} session(s) over the restart, {} not carried over (DEBUG logging of {} gives the reasons)",
                action, carriedOver, skipped, VaadinSessionCarrier.class.getName());
        } else if (carriedOver > 0) {
            LOG.info("{} {} session(s) over the restart", action, carriedOver);
        }
    }

    /**
     * Stores a restored session with its original inactivity deadline, which the restart does not extend. The
     * store times a session out from when it was last saved or found, for its inactivity interval: the session
     * is saved with the time it has left as its interval, and gets its own interval back for the requests that
     * follow.
     */
    private void save(CarriedSession session, CarriedSessions.SerializedSession serialized) {
        Duration maxInactive = serialized.maxInactive();
        if (maxInactive == null || maxInactive.isNegative()) {
            sessionStore.save(session).join();
            return;
        }
        Duration remaining = Duration.between(Instant.now(), serialized.lastAccessedTime().plus(maxInactive));
        session.setMaxInactiveInterval(remaining.isNegative() ? Duration.ZERO : remaining);
        try {
            sessionStore.save(session).join();
        } finally {
            session.setMaxInactiveInterval(maxInactive);
            session.setLastAccessedTime(serialized.lastAccessedTime());
        }
    }

    private Object deserialize(byte[] bytes) throws IOException, ClassNotFoundException {
        try (ObjectInputStream in = new GenerationObjectInputStream(new ByteArrayInputStream(bytes), classLoader)) {
            return in.readObject();
        }
    }

    /**
     * Reads objects with the classes of the running generation.
     */
    private static final class GenerationObjectInputStream extends ObjectInputStream {

        private final ClassLoader classLoader;

        GenerationObjectInputStream(InputStream in, ClassLoader classLoader) throws IOException {
            super(in);
            this.classLoader = classLoader;
        }

        @Override
        protected Class<?> resolveClass(ObjectStreamClass desc) throws IOException, ClassNotFoundException {
            try {
                return Class.forName(desc.getName(), false, classLoader);
            } catch (ClassNotFoundException e) {
                return super.resolveClass(desc);
            }
        }

        @Override
        @SuppressWarnings("deprecation")
        protected Class<?> resolveProxyClass(String[] interfaces) throws IOException, ClassNotFoundException {
            Class<?>[] resolvedInterfaces = new Class<?>[interfaces.length];
            try {
                for (int i = 0; i < interfaces.length; i++) {
                    resolvedInterfaces[i] = Class.forName(interfaces[i], false, classLoader);
                }
                return Proxy.getProxyClass(classLoader, resolvedInterfaces);
            } catch (ClassNotFoundException | IllegalArgumentException e) {
                return super.resolveProxyClass(interfaces);
            }
        }
    }

    private static final class LockTimeoutException extends Exception {
    }

    /**
     * A session restored under its id.
     */
    private static final class CarriedSession extends InMemorySession {

        CarriedSession(String id, Instant creationTime, Duration maxInactive) {
            super(id, creationTime, maxInactive);
            setNew(false);
        }
    }
}
