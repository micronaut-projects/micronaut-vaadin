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
package io.micronaut.vaadin.scope;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.HasElement;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.ExtendedClientDetails;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.server.UIInitEvent;
import com.vaadin.flow.server.UIInitListener;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.Registration;
import io.micronaut.context.scope.BeanCreationContext;
import io.micronaut.context.scope.CreatedBean;
import io.micronaut.core.annotation.Internal;
import io.micronaut.inject.BeanIdentifier;
import io.micronaut.vaadin.MicronautInstantiator;
import io.micronaut.vaadin.annotation.RouteScope;
import io.micronaut.vaadin.annotation.RouteScopeOwner;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Implements {@link RouteScope}: each bean belongs to a navigation target or layout, its owner, and is
 * destroyed when its owner leaves the navigation chain.
 *
 * <p>The beans of a browser window are kept in the {@code VaadinSession}, under the name of the window, as
 * the Spring integration of Vaadin does: when the page is reloaded, the new UI of the window takes the
 * beans of the old one over, as long as their owners stay in its navigation chain. The beans of a closed
 * window go with the session. A UI without a window name keeps its beans to itself, and they are destroyed
 * when it closes, as does a UI whose window name another open UI already holds, such as a duplicated tab.</p>
 *
 * <p>It is also the {@link UIInitListener} that follows the navigation of every UI.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
// Serializable only as Vaadin's UIInitListener is: the scope is a bean, which is never serialized
@SuppressWarnings("java:S2055")
@Internal
@Singleton
final class VaadinRouteScope extends AbstractVaadinScope<RouteScope> implements UIInitListener {

    VaadinRouteScope() {
        super(RouteScope.class);
    }

    @Override
    public void uiInit(UIInitEvent event) {
        UI ui = event.getUI();
        Navigation navigation = new Navigation();
        ComponentUtil.setData(ui, Navigation.class, navigation);
        // the listeners refer to the scope through its handle: Vaadin serializes them with the session. A navigation
        // follows the beans the UI has, and allocates none
        ScopeHandle handle = handle();
        Registration beforeEnter = ui.addBeforeEnterListener(e -> navigation.beforeEnter(e, store(handle, ui, false)));
        Registration afterNavigation = ui.addAfterNavigationListener(e -> navigation.afterNavigation(e, store(handle, ui, false)));
        ui.addDetachListener(e -> {
            if (ui.isClosing()) {
                beforeEnter.remove();
                afterNavigation.remove();
                ComponentUtil.setData(ui, Navigation.class, null);
                close(handle, ui, navigation);
            }
        });
    }

    @Override
    protected @Nullable Map<BeanIdentifier, CreatedBean<?>> getScopeMap(boolean forCreation) {
        UI ui = currentUI(forCreation);
        if (ui == null) {
            return null;
        }
        RouteBeanStore store = store(handle(), ui, forCreation);
        return store == null ? null : store.beans();
    }

    @Override
    protected <T> CreatedBean<T> doCreate(BeanCreationContext<T> creationContext) {
        UI ui = currentUI(true);
        Navigation navigation = ComponentUtil.getData(ui, Navigation.class);
        if (navigation == null) {
            throw new IllegalStateException("The route scope is not available for this UI: the Vaadin service in use is not a MicronautVaadinServletService");
        }
        // a UI read back from a serialized session has its chain, but no navigation has told the scope yet
        VaadinSession session = ui.getSession();
        UnaryOperator<Class<?>> applicationClass = session != null && session.getService() != null
            ? session.getService().getInstantiator()::getApplicationClass
            : MicronautInstantiator::unwrapIntercepted;
        navigation.restoreChain(ui.getInternals().getActiveRouterTargetsChain(), applicationClass);
        Class<?> declaredOwner = creationContext.definition().classValue(RouteScopeOwner.class).orElse(null);
        Class<?> owner;
        if (declaredOwner != null) {
            if (!navigation.isActive(declaredOwner)) {
                throw new IllegalStateException("Cannot create the @RouteScope bean " + creationContext.definition().getBeanType().getName()
                    + ": its owner " + declaredOwner.getName() + " is not in the navigation chain of the current UI");
            }
            owner = declaredOwner;
        } else {
            owner = navigation.currentTarget;
            if (owner == null) {
                throw new IllegalStateException("Cannot create the @RouteScope bean " + creationContext.definition().getBeanType().getName()
                    + ": the current UI has no navigation target. Name its owner with @RouteScopeOwner");
            }
        }
        CreatedBean<T> created = super.doCreate(creationContext);
        // a store is created when the UI has none
        Objects.requireNonNull(store(handle(), ui, true)).own(creationContext.id(), owner);
        return created;
    }

    /**
     * The store of a UI: the one it holds, or the store of its window when no other open UI holds it, such as
     * the store a reloaded page left, or a store of its own otherwise.
     *
     * @param handle The handle of the scope
     * @param ui     The UI
     * @param create Whether to create the store of a UI that has none
     * @return The store, now held by the UI, or {@code null} if the UI has none and none was to be created
     */
    private static @Nullable RouteBeanStore store(ScopeHandle handle, UI ui, boolean create) {
        VaadinSession session = ui.getSession();
        RouteStores stores = create ? stores(handle, session) : session.getAttribute(RouteStores.class);
        if (stores == null) {
            return null;
        }
        Map<String, RouteBeanStore> byKey = stores.byKey();
        String windowKey = key(ui);
        Navigation navigation = ComponentUtil.getData(ui, Navigation.class);
        RouteBeanStore held = navigation == null ? null : navigation.store;
        if (navigation != null && held != null && navigation.key != null && byKey.get(navigation.key) == held) {
            if (!windowKey.equals(navigation.windowKey)) {
                lateWindowName(ui, navigation, byKey, windowKey);
            }
            return held;
        }
        String key = windowKey;
        RouteBeanStore store = byKey.get(key);
        if (store != null && heldByAnother(store, ui)) {
            key = uiKey(ui);
            store = byKey.get(key);
        }
        if (store == null) {
            if (!create) {
                return null;
            }
            store = new RouteBeanStore();
            byKey.put(key, store);
        }
        if (store.ui != ui && navigation != null && navigation.currentTarget != null) {
            // the UI navigated before it took the store over, as when its window name arrived after the navigation:
            // the beans of the owners outside its chain are destroyed, as the navigation would have done
            store.navigated(navigation.active());
        }
        // a reload: the new UI of the window takes the beans over
        store.ui = ui;
        if (navigation != null) {
            navigation.hold(store, key, windowKey);
        }
        return store;
    }

    /**
     * The window name of a UI arrived after it stored beans: its store becomes the one of the window, and takes over
     * the beans a previous page of the window left there, unless another open UI holds them.
     */
    private static void lateWindowName(UI ui, Navigation navigation, Map<String, RouteBeanStore> byKey, String windowKey) {
        RouteBeanStore held = navigation.store;
        RouteBeanStore window = byKey.get(windowKey);
        if (held != null && (window == null || !heldByAnother(window, ui))) {
            if (window != null) {
                // the beans the UI already uses win: those of the window it also has, or whose owners it is not on,
                // are destroyed
                held.absorb(window, navigation::isActive);
            }
            byKey.remove(navigation.key, held);
            byKey.put(windowKey, held);
            navigation.key = windowKey;
        }
        navigation.windowKey = windowKey;
    }

    private static boolean heldByAnother(RouteBeanStore store, UI ui) {
        UI holder = store.ui;
        return holder != null && holder != ui && !holder.isClosing();
    }

    private static RouteStores stores(ScopeHandle handle, VaadinSession session) {
        RouteStores stores = session.getAttribute(RouteStores.class);
        if (stores == null) {
            RouteStores created = new RouteStores();
            session.setAttribute(RouteStores.class, created);
            session.addSessionDestroyListener(e -> created.byKey().values().forEach(store -> destroyRoutes(handle, store)));
            stores = created;
        }
        return stores;
    }

    /**
     * Releases the beans of a closing UI. Vaadin closes the UI of a page that unloads, before the UI that
     * reloads the page exists: the beans of a named window are therefore kept for its next UI, which drops
     * those whose owners it does not navigate to, and go with the session otherwise. The beans of a UI
     * without a window name of its own are destroyed, and so is the empty store of a window.
     */
    private static void close(ScopeHandle handle, UI ui, Navigation navigation) {
        reconcileWindowName(ui, navigation);
        RouteBeanStore store = navigation.store;
        String key = navigation.key;
        navigation.hold(null, null, null);
        if (store == null || key == null || store.ui != ui) {
            // a newer UI of the window holds the beans
            return;
        }
        store.ui = null;
        if (key.equals(uiKey(ui)) || store.isEmpty()) {
            VaadinSession session = ui.getSession();
            RouteStores stores = session == null ? null : session.getAttribute(RouteStores.class);
            if (stores != null) {
                stores.byKey().remove(key, store);
            }
            destroyRoutes(handle, store);
        }
    }

    /**
     * The window name of a closing UI may have arrived after its last lookup: its store becomes the one of the window
     * first, so that the next page of the window takes the beans over rather than losing them.
     */
    private static void reconcileWindowName(UI ui, Navigation navigation) {
        RouteBeanStore held = navigation.store;
        String key = navigation.key;
        VaadinSession session = ui.getSession();
        RouteStores stores = session == null ? null : session.getAttribute(RouteStores.class);
        if (held == null || key == null || stores == null || held.ui != ui) {
            return;
        }
        String windowKey = key(ui);
        if (!windowKey.equals(navigation.windowKey) && stores.byKey().get(key) == held) {
            lateWindowName(ui, navigation, stores.byKey(), windowKey);
        }
    }

    private static void destroyRoutes(ScopeHandle handle, RouteBeanStore store) {
        store.closeLeaving();
        handle.destroy(store);
    }

    private static String key(UI ui) {
        ExtendedClientDetails details = ui.getInternals().getExtendedClientDetails();
        String windowName = details == null ? null : details.getWindowName();
        return windowName == null ? uiKey(ui) : "window:" + windowName;
    }

    private static String uiKey(UI ui) {
        return "ui:" + ui.getUIId();
    }

    private static @Nullable UI currentUI(boolean required) {
        UI ui = UI.getCurrent();
        if (ui == null && required) {
            throw new IllegalStateException("No UI is bound to the current thread: a @RouteScope bean can only be resolved while Vaadin processes a request");
        }
        return ui;
    }

    /**
     * The navigation chain of one UI, and the store it holds.
     */
    static final class Navigation implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private transient @Nullable Class<?> currentTarget;
        private transient List<Class<?>> currentLayouts = List.of();
        // the store the UI holds, under its key in the session, and the key of the window when the UI took it
        private transient @Nullable RouteBeanStore store;
        private transient @Nullable String key;
        private transient @Nullable String windowKey;

        /**
         * Takes the chain of a UI that shows a view but whose navigation the scope did not follow, such as a UI
         * read back from a serialized session.
         *
         * @param chain The active chain of the UI: its navigation target, then its layouts
         */
        void restoreChain(List<? extends HasElement> chain) {
            restoreChain(chain, MicronautInstantiator::unwrapIntercepted);
        }

        void restoreChain(List<? extends HasElement> chain, UnaryOperator<Class<?>> applicationClass) {
            if (currentTarget != null || chain.isEmpty()) {
                return;
            }
            currentTarget = applicationClass.apply(chain.get(0).getClass());
            List<Class<?>> layouts = new ArrayList<>();
            for (HasElement layout : chain.subList(1, chain.size())) {
                layouts.add(applicationClass.apply(layout.getClass()));
            }
            currentLayouts = List.copyOf(layouts);
        }

        boolean isActive(Class<?> owner) {
            return owner.equals(currentTarget) || currentLayouts.contains(owner);
        }

        Set<Class<?>> active() {
            Set<Class<?>> active = new HashSet<>(currentLayouts);
            if (currentTarget != null) {
                active.add(currentTarget);
            }
            return active;
        }

        void hold(@Nullable RouteBeanStore store, @Nullable String key, @Nullable String windowKey) {
            this.store = store;
            this.key = key;
            this.windowKey = windowKey;
        }

        void beforeEnter(BeforeEnterEvent event, @Nullable RouteBeanStore store) {
            enter(event.getNavigationTarget(), List.copyOf(event.getLayouts()), store);
        }

        /**
         * A navigation enters a target below its layouts.
         *
         * @param target  The navigation target
         * @param layouts Its layouts
         * @param store   The store of the UI, if it has one
         */
        void enter(Class<?> target, List<Class<?>> layouts, @Nullable RouteBeanStore store) {
            currentTarget = target;
            currentLayouts = List.copyOf(layouts);
            if (store != null) {
                store.enter(active());
            }
        }

        void afterNavigation(AfterNavigationEvent event, @Nullable RouteBeanStore store) {
            List<Class<?>> chain = new ArrayList<>();
            for (HasElement element : event.getActiveChain()) {
                chain.add(element.getClass());
            }
            navigated(chain, store);
        }

        /**
         * A navigation completed: the store keeps the beans of the owners in its chain.
         *
         * @param chain The classes of the components of the navigation chain
         * @param store The store of the UI, if it has one
         */
        void navigated(List<Class<?>> chain, @Nullable RouteBeanStore store) {
            if (store == null) {
                return;
            }
            Set<Class<?>> active = new HashSet<>();
            for (Class<?> type : chain) {
                active.add(registeredType(type));
            }
            store.navigated(active);
        }

        /**
         * The class that the navigation entered for a component of its chain: a custom instantiator may create the
         * route or a layout as a subclass of the class that is registered for it.
         *
         * @param type The class of the component
         * @return The registered class that the component is an instance of, else its own class
         */
        private Class<?> registeredType(Class<?> type) {
            if (isActive(type)) {
                return type;
            }
            // the most specific of the registered classes that the component is an instance of: a layout may extend
            // another layout of the chain
            Class<?> match = mostSpecific(null, currentTarget, type);
            for (Class<?> layout : currentLayouts) {
                match = mostSpecific(match, layout, type);
            }
            return match == null ? type : match;
        }

        private static @Nullable Class<?> mostSpecific(@Nullable Class<?> match, @Nullable Class<?> registered, Class<?> type) {
            if (registered != null && registered.isAssignableFrom(type) && (match == null || match.isAssignableFrom(registered))) {
                return registered;
            }
            return match;
        }

        @Serial
        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            // the next navigation sets the chain again, and the next lookup the store
            currentLayouts = List.of();
        }
    }

    /**
     * The stores of the windows of a session, by window name, or by UI for a UI without one.
     */
    static final class RouteStores implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private transient @Nullable Map<String, RouteBeanStore> byKey;

        synchronized Map<String, RouteBeanStore> byKey() {
            if (byKey == null) {
                byKey = new ConcurrentHashMap<>();
            }
            return byKey;
        }
    }

    /**
     * The beans of one window, with the owner of each, and the UI that holds them.
     */
    static final class RouteBeanStore extends BeanStore {

        @Serial
        private static final long serialVersionUID = 1L;

        private transient Map<BeanIdentifier, Class<?>> owners = new ConcurrentHashMap<>();
        // the beans whose owners left the chain of a navigation that has not completed: a reroute back to their owner
        // keeps them, and they are destroyed once the navigation completes otherwise
        private transient Map<OwnedId, CreatedBean<?>> leaving = new ConcurrentHashMap<>();
        private transient @Nullable UI ui;

        /**
         * A navigation enters a chain: the beans of the owners outside it are set aside, so that the chain does not
         * see them, until the navigation completes.
         *
         * @param active The classes of the chain entered
         */
        void enter(Set<Class<?>> active) {
            // the departing beans go aside first: a bean of the same identifier may be returning to its owner
            owners.entrySet().removeIf(entry -> {
                if (active.contains(entry.getValue())) {
                    return false;
                }
                CreatedBean<?> bean = beans().remove(entry.getKey());
                if (bean != null) {
                    CreatedBean<?> previous = leaving.put(new OwnedId(entry.getValue(), entry.getKey()), bean);
                    if (previous != null && previous != bean) {
                        previous.close();
                    }
                }
                return true;
            });
            // a reroute back to their owner
            leaving.entrySet().removeIf(entry -> {
                OwnedId key = entry.getKey();
                if (active.contains(key.owner()) && beans().putIfAbsent(key.id(), entry.getValue()) == null) {
                    owners.put(key.id(), key.owner());
                    return true;
                }
                return false;
            });
        }

        /**
         * Records the owner of a bean of this store.
         *
         * @param id    The bean identifier
         * @param owner The owner
         */
        void own(BeanIdentifier id, Class<?> owner) {
            owners.put(id, owner);
        }

        /**
         * @return Whether the store has no beans
         */
        boolean isEmpty() {
            return beans().isEmpty() && leaving.isEmpty();
        }

        /**
         * Takes over the beans of another store of the same window, those of the owners in the navigation chain of
         * the UI: the others, and those this store already has under the same identifier, are destroyed.
         *
         * @param other  The other store, left empty
         * @param active Whether an owner is in the navigation chain of the UI
         */
        void absorb(RouteBeanStore other, Predicate<Class<?>> active) {
            other.closeLeaving();
            for (BeanIdentifier id : List.copyOf(other.beans().keySet())) {
                CreatedBean<?> bean = other.beans().remove(id);
                Class<?> owner = other.owners.remove(id);
                if (bean == null) {
                    continue;
                }
                if (owner != null && active.test(owner) && beans().putIfAbsent(id, bean) == null) {
                    owners.put(id, owner);
                } else {
                    bean.close();
                }
            }
            other.owners.clear();
        }

        /**
         * A navigation completed: the beans of the owners outside its chain are destroyed.
         *
         * @param active The owners of the navigation chain
         */
        void navigated(Set<Class<?>> active) {
            owners.entrySet().removeIf(entry -> {
                if (active.contains(entry.getValue())) {
                    return false;
                }
                CreatedBean<?> bean = beans().remove(entry.getKey());
                if (bean != null) {
                    bean.close();
                }
                return true;
            });
            closeLeaving();
        }

        /**
         * Destroys the beans set aside by a navigation.
         */
        void closeLeaving() {
            for (OwnedId key : List.copyOf(leaving.keySet())) {
                CreatedBean<?> bean = leaving.remove(key);
                if (bean != null) {
                    bean.close();
                }
            }
        }

        @Serial
        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            // like the beans, the bookkeeping of the routes is not carried over a serialization of the session
            owners = new ConcurrentHashMap<>();
            leaving = new ConcurrentHashMap<>();
        }

        /**
         * A bean identifier under one owner: two owners may each hold a bean of the same identifier.
         *
         * @param owner The owner
         * @param id    The bean identifier
         */
        private record OwnedId(Class<?> owner, BeanIdentifier id) {
        }
    }
}
