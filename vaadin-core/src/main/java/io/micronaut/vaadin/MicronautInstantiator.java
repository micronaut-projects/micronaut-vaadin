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
package io.micronaut.vaadin;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.di.DefaultInstantiator;
import com.vaadin.flow.i18n.DefaultI18NProvider;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.router.PageTitleGenerator;
import com.vaadin.flow.server.InitParameters;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.auth.MenuAccessControl;
import io.micronaut.context.BeanContext;
import io.micronaut.context.event.ApplicationEventPublisher;
import io.micronaut.context.exceptions.NonUniqueBeanException;
import io.micronaut.core.type.Argument;

import java.io.Serial;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Creates the views, layouts and other components of Vaadin with the Micronaut bean context, so they
 * receive dependency injection.
 *
 * <p>A class with a bean definition (a view, a layout, an error view, or any other bean) is resolved
 * from the bean context. Any other class is instantiated by Vaadin, as without Micronaut.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
public class MicronautInstantiator extends DefaultInstantiator {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final String INTERCEPTED = "io.micronaut.aop.Intercepted";

    private final transient BeanContext beanContext;
    // the provider for the locales recorded in a native image, or none, once the record has been looked up
    private final transient AtomicReference<RecordedI18NProvider> recordedI18NProvider = new AtomicReference<>();

    /**
     * @param service     The Vaadin service
     * @param beanContext The bean context
     */
    public MicronautInstantiator(VaadinService service, BeanContext beanContext) {
        super(service);
        this.beanContext = beanContext;
    }

    @Override
    public Stream<VaadinServiceInitListener> getServiceInitListeners() {
        @SuppressWarnings("unchecked")
        ApplicationEventPublisher<ServiceInitEvent> publisher = beanContext.getBean(Argument.of(ApplicationEventPublisher.class, ServiceInitEvent.class));
        // makes ServiceInitEvent observable with @EventListener
        VaadinServiceInitListener publishing = publisher::publishEvent;
        return Stream.concat(
            super.getServiceInitListeners(),
            Stream.concat(Stream.of(publishing), beanContext.getBeansOfType(VaadinServiceInitListener.class).stream())
        );
    }

    @Override
    public <T> T getOrCreate(Class<T> type) {
        try {
            Optional<T> bean = beanContext.findBean(type);
            if (bean.isPresent()) {
                return bean.get();
            }
        } catch (NonUniqueBeanException e) {
            if (beanContext.containsBean(type) && !type.isInterface()) {
                return beanContext.createBean(type);
            }
            throw e;
        }
        return super.getOrCreate(type);
    }

    @Override
    public <T extends Component> T createComponent(Class<T> componentClass) {
        // a bean of that very class: the beans of its subclasses, such as the views extending Div, are other components
        boolean bean = beanContext.getBeanDefinitions(componentClass).stream()
            .anyMatch(definition -> definition.getBeanType().equals(componentClass));
        return bean ? beanContext.createBean(componentClass) : super.createComponent(componentClass);
    }

    @Override
    public I18NProvider getI18NProvider() {
        return findUnique(I18NProvider.class).orElseGet(this::defaultI18NProvider);
    }

    /**
     * The provider of Flow for the translations of the application. In a native image, which cannot list the files of
     * the translations, it provides the locales recorded when the image was built.
     */
    private I18NProvider defaultI18NProvider() {
        RecordedI18NProvider recorded = recordedI18NProvider.get();
        if (recorded == null) {
            recordedI18NProvider.compareAndSet(null, new RecordedI18NProvider(readRecordedI18NProvider()));
            recorded = recordedI18NProvider.get();
        }
        return recorded.provider().orElseGet(super::getI18NProvider);
    }

    private Optional<I18NProvider> readRecordedI18NProvider() {
        if (getInitProperty(InitParameters.I18N_PROVIDER) != null) {
            return Optional.empty();
        }
        ClassLoader classLoader = getClassLoader();
        return TranslationLocales.read(classLoader).map(locales -> new DefaultI18NProvider(locales, classLoader));
    }

    @Override
    public MenuAccessControl getMenuAccessControl() {
        return findUnique(MenuAccessControl.class).orElseGet(super::getMenuAccessControl);
    }

    @Override
    public PageTitleGenerator getPageTitleGenerator() {
        return findUnique(PageTitleGenerator.class).orElseGet(super::getPageTitleGenerator);
    }

    @Override
    public Class<?> getApplicationClass(Class<?> clazz) {
        Class<?> type = super.getApplicationClass(clazz);
        while (type.getSuperclass() != null && isIntercepted(type)) {
            type = type.getSuperclass();
        }
        return type;
    }

    private <T> Optional<T> findUnique(Class<T> type) {
        try {
            return beanContext.findBean(type);
        } catch (NonUniqueBeanException _) {
            return Optional.empty();
        }
    }

    private static boolean isIntercepted(Class<?> type) {
        for (Class<?> i : type.getInterfaces()) {
            if (INTERCEPTED.equals(i.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The outcome of looking the record of a native image up: a provider, or none.
     *
     * @param provider The provider for the recorded locales
     */
    private record RecordedI18NProvider(Optional<I18NProvider> provider) {
    }
}
