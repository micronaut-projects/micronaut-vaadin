package io.micronaut.vaadin;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinServletService;
import com.vaadin.flow.server.auth.MenuAccessControl;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.BeanContext;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.exceptions.NonUniqueBeanException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.startup.app.HomeView;
import io.micronaut.vaadin.startup.app.TestInitListener;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin's instantiator backed by the bean context.
 */
@MicronautTest(startApplication = false)
@Property(name = "spec.name", value = "MicronautInstantiatorTest")
class MicronautInstantiatorTest {

    @Inject
    BeanContext beanContext;

    private MicronautInstantiator instantiator() {
        return new MicronautInstantiator(new VaadinServletService() {
        }, beanContext);
    }

    @Test
    void beansComeFromTheBeanContext() {
        MicronautInstantiator instantiator = instantiator();
        assertSame(beanContext.getBean(Translations.class), instantiator.getOrCreate(Translations.class));
        // a class with several beans resolves the exact bean while preserving its scope; an interface with several cannot
        assertSame(beanContext.getBean(Animal.class), instantiator.getOrCreate(Animal.class));
        assertThrows(NonUniqueBeanException.class, () -> instantiator.getOrCreate(Named.class));
    }

    @Test
    void viewsThatAreBeansAreCreatedByTheBeanContext() {
        MicronautInstantiator instantiator = instantiator();
        HomeView first = instantiator.createComponent(HomeView.class);
        assertNotSame(first, instantiator.createComponent(HomeView.class));
        assertSame(beanContext.getBean(ScopedPanel.class), instantiator.createComponent(ScopedPanel.class));
        assertEquals(Div.class, instantiator.createComponent(Div.class).getClass());
    }

    @Test
    void duplicateServiceBeansFailFast() {
        try (ApplicationContext duplicateContext = ApplicationContext.run(Map.of("spec.name", "DuplicateMenuAccessControlTest"))) {
            MicronautInstantiator instantiator = new MicronautInstantiator(new VaadinServletService() {
            }, duplicateContext);
            assertThrows(NonUniqueBeanException.class, instantiator::getMenuAccessControl);
        }
    }

    @Test
    void spiListenersThatAreAlsoBeansAreNotRegisteredTwice() {
        ClassLoader spiLoader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            public Enumeration<URL> getResources(String name) {
                if ("META-INF/services/com.vaadin.flow.server.VaadinServiceInitListener".equals(name)) {
                    try {
                        byte[] bytes = (TestInitListener.class.getName() + "\n").getBytes(StandardCharsets.UTF_8);
                        URL url = URL.of(java.net.URI.create("memory://localhost/services"), new URLStreamHandler() {
                            @Override
                            protected URLConnection openConnection(URL u) {
                                return new URLConnection(u) {
                                    @Override
                                    public void connect() {
                                    }

                                    @Override
                                    public InputStream getInputStream() {
                                        return new ByteArrayInputStream(bytes);
                                    }
                                };
                            }
                        });
                        return Collections.enumeration(List.of(url));
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                return Collections.emptyEnumeration();
            }
        };
        VaadinServletService service = new VaadinServletService() {
            @Override
            public ClassLoader getClassLoader() {
                return spiLoader;
            }
        };
        MicronautInstantiator instantiator = new MicronautInstantiator(service, beanContext);
        long count = instantiator.getServiceInitListeners()
            .filter(listener -> TestInitListener.class.equals(listener.getClass()))
            .count();
        assertEquals(1, count);
    }

    @Test
    void theServicesOfVaadinAreBeansWhenTheApplicationDefinesThem() {
        MicronautInstantiator instantiator = instantiator();
        assertSame(beanContext.getBean(Translations.class), instantiator.getI18NProvider());
        assertEquals(HomeView.class, instantiator.getApplicationClass(HomeView.class));
    }

    @Test
    void theInitListenersIncludeTheBeans() {
        Set<Class<?>> listeners = instantiator().getServiceInitListeners()
            .map(VaadinServiceInitListener::getClass)
            .collect(Collectors.toSet());
        assertTrue(listeners.contains(TestInitListener.class), listeners.toString());
    }

    /**
     * The translations of the application.
     */
    @Singleton
    @Requires(property = "spec.name", value = "MicronautInstantiatorTest")
    static class Translations implements I18NProvider {
        @Override
        public List<Locale> getProvidedLocales() {
            return List.of(Locale.ENGLISH);
        }

        @Override
        public String getTranslation(String key, Locale locale, Object... params) {
            return key;
        }
    }

    interface Named {
    }

    @Singleton
    @Requires(property = "spec.name", value = "MicronautInstantiatorTest")
    static class Animal implements Named {
    }

    @Singleton
    @Requires(property = "spec.name", value = "MicronautInstantiatorTest")
    static class Dog extends Animal {
    }

    @Singleton
    @Requires(property = "spec.name", value = "MicronautInstantiatorTest")
    static class ScopedPanel extends Div {
    }

    @Singleton
    @Requires(property = "spec.name", value = "DuplicateMenuAccessControlTest")
    static class FirstMenuAccessControl implements MenuAccessControl {
        @Override
        public void setPopulateClientSideMenu(PopulateClientMenu populateClientMenu) {
        }

        @Override
        public PopulateClientMenu getPopulateClientSideMenu() {
            return PopulateClientMenu.NEVER;
        }
    }

    @Singleton
    @Requires(property = "spec.name", value = "DuplicateMenuAccessControlTest")
    static class SecondMenuAccessControl implements MenuAccessControl {
        @Override
        public void setPopulateClientSideMenu(PopulateClientMenu populateClientMenu) {
        }

        @Override
        public PopulateClientMenu getPopulateClientSideMenu() {
            return PopulateClientMenu.NEVER;
        }
    }
}
