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
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.server.UIInitEvent;
import com.vaadin.flow.server.UIInitListener;
import com.vaadin.flow.shared.Registration;
import io.micronaut.context.scope.BeanCreationContext;
import io.micronaut.context.scope.CreatedBean;
import io.micronaut.core.annotation.Internal;
import org.jspecify.annotations.Nullable;
import io.micronaut.inject.BeanIdentifier;
import io.micronaut.vaadin.annotation.RouteScope;
import io.micronaut.vaadin.annotation.RouteScopeOwner;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serial;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Implements {@link RouteScope}: the beans are stored on the current {@code UI} and each belongs to a
 * navigation target or layout, its owner. A bean is destroyed when its owner leaves the navigation
 * chain, or when the UI closes.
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
        RouteBeanStore store = new RouteBeanStore();
        ComponentUtil.setData(ui, RouteBeanStore.class, store);
        Registration beforeEnter = ui.addBeforeEnterListener(store::beforeEnter);
        Registration afterNavigation = ui.addAfterNavigationListener(store::afterNavigation);
        Registration sessionDestroy = ui.getSession().addSessionDestroyListener(e -> destroyRoutes(store));
        ui.addDetachListener(e -> {
            if (ui.isClosing()) {
                beforeEnter.remove();
                afterNavigation.remove();
                sessionDestroy.remove();
                ComponentUtil.setData(ui, RouteBeanStore.class, null);
                destroyRoutes(store);
            }
        });
    }

    private void destroyRoutes(RouteBeanStore store) {
        store.closeLeaving();
        destroy(store);
    }

    @Override
    protected @Nullable Map<BeanIdentifier, CreatedBean<?>> getScopeMap(boolean forCreation) {
        RouteBeanStore store = currentStore(forCreation);
        return store == null ? null : store.beans();
    }

    @Override
    protected <T> CreatedBean<T> doCreate(BeanCreationContext<T> creationContext) {
        RouteBeanStore store = currentStore(true);
        Class<?> declaredOwner = creationContext.definition().classValue(RouteScopeOwner.class).orElse(null);
        Class<?> owner;
        if (declaredOwner != null) {
            if (!store.isActive(declaredOwner)) {
                throw new IllegalStateException("Cannot create the @RouteScope bean " + creationContext.definition().getBeanType().getName()
                    + ": its owner " + declaredOwner.getName() + " is not in the navigation chain of the current UI");
            }
            owner = declaredOwner;
        } else {
            owner = store.currentTarget;
            if (owner == null) {
                throw new IllegalStateException("Cannot create the @RouteScope bean " + creationContext.definition().getBeanType().getName()
                    + ": the current UI has no navigation target. Name its owner with @RouteScopeOwner");
            }
        }
        CreatedBean<T> created = super.doCreate(creationContext);
        store.own(creationContext.id(), owner);
        return created;
    }

    private static @Nullable RouteBeanStore currentStore(boolean required) {
        UI ui = UI.getCurrent();
        RouteBeanStore store = ui == null ? null : ComponentUtil.getData(ui, RouteBeanStore.class);
        if (store == null && required) {
            if (ui == null) {
                throw new IllegalStateException("No UI is bound to the current thread: a @RouteScope bean can only be resolved while Vaadin processes a request");
            }
            throw new IllegalStateException("The route scope is not available for this UI: the Vaadin service in use is not a MicronautVaadinServletService");
        }
        return store;
    }

    /**
     * The beans of one UI, with the owner of each and the current navigation chain.
     */
    static final class RouteBeanStore extends BeanStore {

        @Serial
        private static final long serialVersionUID = 1L;

        private transient Map<BeanIdentifier, Class<?>> owners = new ConcurrentHashMap<>();
        // the beans whose owners left the chain of a navigation that has not completed: a reroute back to their owner
        // keeps them, and they are destroyed once the navigation completes otherwise
        private transient Map<OwnedId, CreatedBean<?>> leaving = new ConcurrentHashMap<>();
        private transient @Nullable Class<?> currentTarget;
        private transient List<Class<?>> currentLayouts = List.of();

        boolean isActive(Class<?> owner) {
            return owner.equals(currentTarget) || currentLayouts.contains(owner);
        }

        void beforeEnter(BeforeEnterEvent event) {
            List<Class<?>> layouts = List.copyOf(event.getLayouts());
            enter(event.getNavigationTarget(), layouts);
        }

        void afterNavigation(AfterNavigationEvent event) {
            Set<Class<?>> active = new HashSet<>();
            for (HasElement element : event.getActiveChain()) {
                active.add(element.getClass());
            }
            navigated(active);
        }

        /**
         * A navigation enters a target below its layouts: the beans of the owners outside that chain are set aside,
         * so that the target does not see them, until the navigation completes.
         *
         * @param target  The navigation target
         * @param layouts Its layouts
         */
        void enter(Class<?> target, List<Class<?>> layouts) {
            currentTarget = target;
            currentLayouts = List.copyOf(layouts);
            Set<Class<?>> active = new HashSet<>(currentLayouts);
            active.add(target);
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
         * A navigation completed: the beans of the owners outside its chain are destroyed.
         *
         * @param chain The classes of the components of the navigation chain
         */
        void navigated(Set<Class<?>> chain) {
            Set<Class<?>> active = new HashSet<>();
            for (Class<?> type : chain) {
                active.add(registeredType(type));
            }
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
            currentLayouts = List.of();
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
