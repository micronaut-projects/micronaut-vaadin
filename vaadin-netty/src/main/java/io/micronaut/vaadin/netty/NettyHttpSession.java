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
package io.micronaut.vaadin.netty;

import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An HTTP session of the servlet API over a session of Micronaut Session, which keeps it in its store and
 * tracks it with its cookie. Its attributes that are {@link HttpSessionBindingListener}s are told when they are
 * bound to it and unbound from it: replaced, removed, or with the session, when it is invalidated or expires.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyHttpSession implements HttpSession {

    // set on a session whose attributes were unbound when it was invalidated: its deletion from the store does not
    // unbind them again
    private static final String UNBOUND = NettyHttpSession.class.getName() + ".UNBOUND";

    private final AtomicReference<Session> session;
    private final SessionStore<Session> sessionStore;
    private final ServletContext servletContext;
    private final Runnable onInvalidate;
    private volatile boolean invalidated;

    NettyHttpSession(Session session, SessionStore<Session> sessionStore, ServletContext servletContext) {
        this(session, sessionStore, servletContext, () -> { });
    }

    /**
     * @param session        The session of Micronaut
     * @param sessionStore   Its store
     * @param servletContext The servlet context
     * @param onInvalidate   Called when the session is invalidated, before it is deleted: the request that holds it
     *                       forgets it, so that it is not saved again with the response
     */
    NettyHttpSession(Session session, SessionStore<Session> sessionStore, ServletContext servletContext, Runnable onInvalidate) {
        this.session = new AtomicReference<>(session);
        this.sessionStore = sessionStore;
        this.servletContext = servletContext;
        this.onInvalidate = onInvalidate;
    }

    @Override
    public long getCreationTime() {
        checkValid();
        return session.get().getCreationTime().toEpochMilli();
    }

    @Override
    public String getId() {
        return session.get().getId();
    }

    @Override
    public long getLastAccessedTime() {
        checkValid();
        return session.get().getLastAccessedTime().toEpochMilli();
    }

    @Override
    public ServletContext getServletContext() {
        return servletContext;
    }

    @Override
    public void setMaxInactiveInterval(int interval) {
        session.get().setMaxInactiveInterval(Duration.ofSeconds(interval));
    }

    @Override
    public int getMaxInactiveInterval() {
        return (int) session.get().getMaxInactiveInterval().toSeconds();
    }

    @Override
    public @Nullable Object getAttribute(String name) {
        checkValid();
        return session.get().get(name).orElse(null);
    }

    @Override
    public Enumeration<String> getAttributeNames() {
        checkValid();
        return Collections.enumeration(session.get().names().stream().filter(name -> !UNBOUND.equals(name)).toList());
    }

    @Override
    public void setAttribute(String name, @Nullable Object value) {
        if (value == null) {
            removeAttribute(name);
            return;
        }
        checkValid();
        Object old = session.get().get(name).orElse(null);
        if (value != old && value instanceof HttpSessionBindingListener listener) {
            listener.valueBound(new HttpSessionBindingEvent(this, name, value));
        }
        session.get().put(name, value);
        if (old != null && old != value && old instanceof HttpSessionBindingListener listener) {
            listener.valueUnbound(new HttpSessionBindingEvent(this, name, old));
        }
    }

    @Override
    public void removeAttribute(String name) {
        checkValid();
        Object old = session.get().get(name).orElse(null);
        session.get().remove(name);
        if (old instanceof HttpSessionBindingListener listener) {
            listener.valueUnbound(new HttpSessionBindingEvent(this, name, old));
        }
    }

    @Override
    public void invalidate() {
        checkValid();
        onInvalidate.run();
        session.get().put(UNBOUND, Boolean.TRUE);
        try {
            // as in a servlet container, the listeners may still read the session while they are unbound
            unbindAll(session.get(), this);
        } finally {
            invalidated = true;
            sessionStore.deleteSession(session.get().getId());
        }
    }

    @Override
    public boolean isNew() {
        checkValid();
        return session.get().isNew();
    }

    /**
     * @param old The session whose id is changed
     * @return Whether it was not marked before
     */
    static boolean markMigrated(Session old) {
        boolean unmarked = old.get(UNBOUND).isEmpty();
        old.put(UNBOUND, Boolean.TRUE);
        return unmarked;
    }

    static void unmarkMigrated(Session old) {
        old.remove(UNBOUND);
    }

    void replace(Session next) {
        session.set(next);
    }

    /**
     * Unbinds the attributes of a session that the store destroyed, when it expired, unless they were unbound when
     * it was invalidated.
     *
     * @param destroyed      The destroyed session
     * @param sessionStore   Its store
     * @param servletContext The servlet context
     */
    static void destroyed(Session destroyed, SessionStore<Session> sessionStore, ServletContext servletContext) {
        if (destroyed.get(UNBOUND).isPresent()) {
            return;
        }
        destroyed.put(UNBOUND, Boolean.TRUE);
        NettyHttpSession session = new NettyHttpSession(destroyed, sessionStore, servletContext);
        try {
            unbindAll(destroyed, session);
        } finally {
            session.invalidated = true;
        }
    }

    private static void unbindAll(Session session, HttpSession source) {
        List<String> names = session.names().stream().filter(name -> !UNBOUND.equals(name)).toList();
        RuntimeException failure = null;
        for (String name : names) {
            Object value = session.get(name).orElse(null);
            if (value instanceof HttpSessionBindingListener listener) {
                // a failing listener does not keep the others from being notified: the session is torn down once
                try {
                    listener.valueUnbound(new HttpSessionBindingEvent(source, name, value));
                } catch (RuntimeException e) {
                    if (failure == null) {
                        failure = e;
                    } else if (failure != e) {
                        // a listener may rethrow an exception another one threw, which cannot suppress itself
                        failure.addSuppressed(e);
                    }
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private void checkValid() {
        if (invalidated) {
            throw new IllegalStateException("The session " + session.get().getId() + " was invalidated");
        }
    }
}
