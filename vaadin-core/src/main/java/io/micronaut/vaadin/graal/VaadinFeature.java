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
package io.micronaut.vaadin.graal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentEvent;
import com.vaadin.flow.component.WebComponentExporter;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.di.LookupInitializer;
import com.vaadin.flow.i18n.DefaultI18NProvider;
import com.vaadin.flow.i18n.I18NUtil;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsInvokers;
import com.vaadin.flow.js.JsModuleInvokers;
import com.vaadin.flow.js.JsSnippet;
import com.vaadin.flow.js.JsSnippets;
import com.vaadin.flow.router.HasErrorParameter;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.startup.ClassLoaderAwareServletContainerInitializer;
import io.micronaut.core.annotation.Internal;
import io.micronaut.vaadin.TranslationLocales;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeProxyCreation;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.graalvm.nativeimage.hosted.RuntimeResourceAccess;

import java.util.List;
import java.util.Locale;

/**
 * Registers the classes that Vaadin uses through reflection in a native image. Vaadin reads the
 * annotations, constructors, fields and methods of components and of their events at runtime, so every
 * subclass of {@link Component} and {@link ComponentEvent} that the native image reaches is registered,
 * in the application and in Vaadin's own jars, as the Spring integration of Vaadin does at build time.
 * Vaadin implements the interfaces that declare JavaScript with dynamic proxies, which are registered too.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class VaadinFeature implements Feature {

    private static final List<Class<?>> REFLECTIVE_SUPERTYPES = List.of(
        Component.class,
        ComponentEvent.class,
        HasErrorParameter.class,
        AppShellConfigurator.class,
        WebComponentExporter.class,
        VaadinServiceInitListener.class
    );

    /**
     * Classes of Vaadin that Flow serializes to JSON, or reads, by reflection: the same as the Spring
     * integration of Vaadin registers.
     */
    private static final List<String> REFLECTIVE_CLASSES = List.of(
        "com.vaadin.flow.shared.ui.Dependency",
        "com.vaadin.flow.server.DefaultErrorHandler",
        "com.vaadin.flow.server.InitParameters",
        "com.vaadin.flow.server.menu.MenuData",
        "com.vaadin.flow.server.menu.AvailableViewInfo",
        "com.vaadin.flow.server.menu.AvailableViewInfo$DetailDeserializer",
        "com.vaadin.flow.server.menu.AvailableViewInfo$DetailSerializer",
        "com.vaadin.flow.server.menu.RouteParamType",
        "com.vaadin.flow.component.messages.MessageListItem",
        "tools.jackson.databind.ser.std.ToStringSerializer"
    );

    /**
     * What an interface that declares JavaScript extends: one of them, besides its {@link JsDefinition} annotation.
     */
    private static final List<Class<?>> JAVASCRIPT_DEFINITION_TYPES = List.of(
        JsInvokers.class,
        JsModuleInvokers.class,
        JsSnippets.class
    );

    private static final String COMPONENT_PACKAGE = "com.vaadin.flow.component";

    private static final String ATMOSPHERE_PACKAGE = "org.atmosphere";
    private static final String ATMOSPHERE_FRAMEWORK = ATMOSPHERE_PACKAGE + ".cpr.AtmosphereFramework";
    private static final String ATMOSPHERE_CONTAINER_PREFIX = ATMOSPHERE_PACKAGE + ".container.";
    private static final List<String> UNUSED_ATMOSPHERE_CONTAINERS = List.of(
        "GlassFish",
        "WebLogic",
        "JBoss",
        "Grizzly",
        "Jetty7",
        "Jetty9",
        "JettyAsyncSupport",
        "Tomcat7",
        "NettyCometSupport"
    );

    @Override
    public String getDescription() {
        return "Registers the classes that Vaadin uses through reflection";
    }

    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        for (Class<?> type : LookupInitializer.getDefaultImplementations()) {
            registerAll(type);
        }
        for (Class<?> supertype : REFLECTIVE_SUPERTYPES) {
            access.registerSubtypeReachabilityHandler((duringAnalysis, type) -> registerAll(type), supertype);
        }
        for (Class<?> supertype : JAVASCRIPT_DEFINITION_TYPES) {
            access.registerSubtypeReachabilityHandler((duringAnalysis, type) -> {
                if (type.isInterface() && type.isAnnotationPresent(JsDefinition.class)) {
                    registerProxy(type);
                }
            }, supertype);
        }
        access.registerSubtypeReachabilityHandler((duringAnalysis, type) -> {
            // a type of its own for the snippets that a definition declares
            if (type.isInterface() && type != JsSnippet.class) {
                registerProxy(type);
            }
        }, JsSnippet.class);
        for (String className : REFLECTIVE_CLASSES) {
            Class<?> type = access.findClassByName(className);
            if (type != null) {
                registerAll(type);
            }
        }
        // the translations of components, and the configurations of charts and maps, go to the browser as JSON
        JarClasses.forEachOnClassPath(access, COMPONENT_PACKAGE, VaadinFeature::isSerializedComponentModel,
            VaadinFeature::registerAll);
        // the startup reads the @HandlesTypes of Vaadin's initializers to give each one its types
        access.registerSubtypeReachabilityHandler((duringAnalysis, type) -> RuntimeReflection.register(type),
            ClassLoaderAwareServletContainerInitializer.class);
        // Atmosphere, which carries push, creates its broadcasters, interceptors and factories by name
        JarClasses.forEach(access, ATMOSPHERE_FRAMEWORK, ATMOSPHERE_PACKAGE,
            VaadinFeature::isAtmosphereRuntimeClass, VaadinFeature::registerConstructors);
        registerTranslations(access.getApplicationClassLoader());
    }

    /**
     * Flow's default {@link com.vaadin.flow.i18n.I18NProvider} reads the translations of the application with
     * {@link java.util.ResourceBundle#getBundle(String, java.util.Locale, ClassLoader)}, which finds a bundle in
     * a native image only when it is registered. The bundle is registered when the application has translations, for
     * each locale it has translations of: the image includes only the locale of the build by default, which would
     * leave the others to the default translations.
     */
    private static void registerTranslations(ClassLoader classLoader) {
        List<Locale> locales = I18NUtil.getDefaultTranslationLocales(classLoader);
        if (I18NUtil.containsDefaultTranslation(classLoader) || !locales.isEmpty()) {
            Module module = classLoader.getUnnamedModule();
            RuntimeResourceAccess.addResourceBundle(module, DefaultI18NProvider.BUNDLE_PREFIX);
            if (!locales.isEmpty()) {
                RuntimeResourceAccess.addResourceBundle(module, DefaultI18NProvider.BUNDLE_PREFIX, locales.toArray(Locale[]::new));
            }
            // the image cannot list the files of the translations, which Flow finds the locales by
            RuntimeResourceAccess.addResource(module, TranslationLocales.RESOURCE, TranslationLocales.write(locales));
        } else {
            // registered though absent, so that looking it up finds nothing rather than failing under exact metadata
            RuntimeResourceAccess.addResource(classLoader.getUnnamedModule(), TranslationLocales.RESOURCE);
        }
    }

    /**
     * The translations of components are in classes named after {@code I18n}, or {@code I18N} for the upload,
     * with their inner classes.
     */
    private static boolean isSerializedComponentModel(String className) {
        return isTranslations(className)
            || className.startsWith(COMPONENT_PACKAGE + ".charts.model.")
            || className.startsWith(COMPONENT_PACKAGE + ".map.configuration.");
    }

    private static boolean isAtmosphereRuntimeClass(String className) {
        if (!className.startsWith(ATMOSPHERE_CONTAINER_PREFIX)) {
            return true;
        }
        String simpleName = className.substring(ATMOSPHERE_CONTAINER_PREFIX.length());
        for (String prefix : UNUSED_ATMOSPHERE_CONTAINERS) {
            if (simpleName.startsWith(prefix)) {
                return false;
            }
        }
        return !simpleName.contains("Quarkus");
    }

    private static boolean isTranslations(String className) {
        for (String suffix : new String[] {"I18n", "I18N"}) {
            if (className.endsWith(suffix) || className.contains(suffix + "$")) {
                return true;
            }
        }
        return false;
    }

    private static void registerConstructors(Class<?> type) {
        try {
            RuntimeReflection.register(type);
            RuntimeReflection.register(type.getDeclaredConstructors());
        } catch (LinkageError _) {
            // a class for a container or a library that is not on the class path
        }
    }

    /**
     * Registers an interface that Vaadin implements with a dynamic proxy, and the interfaces it extends: Vaadin reads
     * the annotations and the return types of the methods of all of them.
     */
    private static void registerProxy(Class<?> type) {
        RuntimeProxyCreation.register(type);
        registerHierarchy(type);
    }

    private static void registerHierarchy(Class<?> type) {
        registerAll(type);
        try {
            // Vaadin lists the public methods, with those that the interface inherits
            RuntimeReflection.registerAllMethods(type);
        } catch (LinkageError _) {
            // a class that refers to a library that is not on the class path
        }
        for (Class<?> superInterface : type.getInterfaces()) {
            registerHierarchy(superInterface);
        }
    }

    private static void registerAll(Class<?> type) {
        try {
            RuntimeReflection.register(type);
            RuntimeReflection.registerAllDeclaredConstructors(type);
            RuntimeReflection.registerAllDeclaredMethods(type);
            RuntimeReflection.registerAllDeclaredFields(type);
            RuntimeReflection.register(type.getDeclaredConstructors());
            RuntimeReflection.register(type.getDeclaredMethods());
            RuntimeReflection.register(type.getDeclaredFields());
        } catch (LinkageError _) {
            // a class that refers to a library that is not on the class path
        }
    }
}
