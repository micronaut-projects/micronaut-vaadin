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
package io.micronaut.vaadin.startup;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.WebComponentExporter;
import com.vaadin.flow.component.WebComponentExporterFactory;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.BodySize;
import com.vaadin.flow.component.page.ColorScheme;
import com.vaadin.flow.component.page.Inline;
import com.vaadin.flow.component.page.Meta;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.component.page.Viewport;
import com.vaadin.flow.router.HasErrorParameter;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouteAlias;
import com.vaadin.flow.server.PWA;
import com.vaadin.flow.server.UIInitListener;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.theme.NoTheme;
import com.vaadin.flow.theme.Theme;
import io.micronaut.context.BeanContext;
import io.micronaut.inject.BeanDefinition;
import io.micronaut.inject.ProxyBeanDefinition;
import io.micronaut.inject.qualifiers.Qualifiers;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.lang.annotation.Annotation;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * The Vaadin types of the application, known at compile time. The Micronaut Vaadin processor makes every
 * view, layout, error view, application shell and web component exporter a bean, so their bean
 * definitions replace the classpath scanning of a servlet container. As that scanning does, the index keeps
 * the types of the packages that {@code vaadin.allowed-packages} allows, and drops those of
 * {@code vaadin.blocked-packages}.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
public class VaadinTypeIndex {

    private static final Class<?>[] INSTANTIATED_TYPES = {
        HasErrorParameter.class,
        AppShellConfigurator.class,
        WebComponentExporter.class,
        WebComponentExporterFactory.class
    };

    /**
     * Annotations that Vaadin only accepts on the application shell, or on a web component exporter: the processor makes
     * any other class carrying one a bean, so that Vaadin's validation reports it.
     */
    private static final List<Class<? extends Annotation>> SHELL_ANNOTATIONS = List.of(
        Viewport.class, BodySize.class, Inline.class, Inline.Container.class, Meta.class, Meta.Container.class,
        Push.class, ColorScheme.class, PWA.class, Theme.class, NoTheme.class
    );

    // written by the Micronaut Vaadin processor: one file per type, named after it
    private static final String DEVELOPMENT_TYPES = "META-INF/micronaut-vaadin/development-types/";

    private final BeanContext beanContext;
    private final List<String> allowedPackages;
    private final List<String> blockedPackages;

    /**
     * @param beanContext   The bean context
     * @param configuration The configuration of Vaadin, with the packages to search
     */
    public VaadinTypeIndex(BeanContext beanContext, VaadinConfigurationProperties configuration) {
        this.beanContext = beanContext;
        this.allowedPackages = List.copyOf(configuration.getAllowedPackages());
        this.blockedPackages = List.copyOf(configuration.getBlockedPackages());
    }

    /**
     * @return The views: the classes annotated with {@code @Route}
     */
    public Set<Class<? extends Component>> getRoutes() {
        return componentsWith(Route.class);
    }

    /**
     * @return The automatic layouts: the classes annotated with {@code @Layout}
     */
    public Set<Class<? extends Component>> getLayouts() {
        return componentsWith(Layout.class);
    }

    /**
     * @return The error views: the classes implementing {@code HasErrorParameter}
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Set<Class<? extends HasErrorParameter<?>>> getErrorViews() {
        return (Set) typesOf(HasErrorParameter.class);
    }

    /**
     * @return Every Vaadin type of the application
     */
    public Set<Class<?>> getTypes() {
        Set<Class<?>> types = new LinkedHashSet<>();
        types.addAll(typesWith(Route.class));
        types.addAll(typesWith(RouteAlias.class));
        types.addAll(typesWith(RouteAlias.Container.class));
        types.addAll(typesWith(Layout.class));
        for (Class<?> type : INSTANTIATED_TYPES) {
            types.addAll(typesOf(type));
        }
        for (Class<? extends Annotation> annotation : SHELL_ANNOTATIONS) {
            types.addAll(typesWith(annotation));
        }
        return Collections.unmodifiableSet(types);
    }

    /**
     * The types from which Vaadin's development mode finds the frontend dependencies of the application:
     * every Vaadin type, the {@code UIInitListener} and {@code VaadinServiceInitListener} beans, and the components and
     * the other types with frontend dependencies that the Micronaut Vaadin processor indexed: a custom component used
     * inside a view brings its own modules, and is no bean.
     *
     * @return The entry points of the application for development mode
     */
    public Set<Class<?>> getDevelopmentTypes() {
        Set<Class<?>> types = new LinkedHashSet<>(getTypes());
        types.addAll(typesOf(UIInitListener.class));
        types.addAll(typesOf(VaadinServiceInitListener.class));
        types.addAll(indexedDevelopmentTypes());
        return Collections.unmodifiableSet(types);
    }

    private Set<Class<?>> indexedDevelopmentTypes() {
        Set<Class<?>> types = new LinkedHashSet<>();
        ClassLoader classLoader = beanContext.getClassLoader();
        try {
            for (String name : developmentTypeNames(classLoader)) {
                load(classLoader, name).filter(this::isSearched).ifPresent(types::add);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the index of the types for development mode", e);
        }
        return types;
    }

    /**
     * The names of the types in the index for development mode, in the directories and the JAR files of a class loader.
     *
     * @param classLoader The class loader
     * @return The names of the types
     * @throws IOException If the index cannot be read
     */
    static Set<String> developmentTypeNames(ClassLoader classLoader) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Set<URI> jars = new LinkedHashSet<>();
        Enumeration<URL> locations = classLoader.getResources(DEVELOPMENT_TYPES);
        while (locations.hasMoreElements()) {
            URL location = locations.nextElement();
            switch (location.getProtocol()) {
                case "file" -> addFileNames(location, names);
                case "jar" -> jars.add(jarFile(location));
                default -> {
                    // a location that cannot be listed, such as one of a custom class loader: development mode reads none of it
                }
            }
        }
        // a JAR file without an entry for the directory of the index is not found through it: the JAR files that have a
        // manifest are searched too
        Enumeration<URL> manifests = classLoader.getResources(JarFile.MANIFEST_NAME);
        while (manifests.hasMoreElements()) {
            URL manifest = manifests.nextElement();
            if ("jar".equals(manifest.getProtocol())) {
                jars.add(jarFile(manifest));
            }
        }
        for (URI jar : jars) {
            addJarEntryNames(jar, names);
        }
        return names;
    }

    private static URI jarFile(URL entry) throws IOException {
        URL jar = ((JarURLConnection) entry.openConnection()).getJarFileURL();
        try {
            return jar.toURI();
        } catch (URISyntaxException e) {
            throw new IOException("Cannot read the JAR file " + jar, e);
        }
    }

    private static void addFileNames(URL directory, Set<String> names) throws IOException {
        try (Stream<Path> files = Files.list(Path.of(directory.toURI()))) {
            files.filter(Files::isRegularFile).forEach(file -> names.add(file.getFileName().toString()));
        } catch (URISyntaxException e) {
            throw new IOException("Cannot list the index for development mode at " + directory, e);
        }
    }

    private static void addJarEntryNames(URI jar, Set<String> names) throws IOException {
        JarURLConnection connection = (JarURLConnection) URI.create("jar:" + jar + "!/").toURL().openConnection();
        connection.setUseCaches(false);
        try (JarFile file = connection.getJarFile()) {
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                String entry = entries.nextElement().getName();
                if (entry.length() > DEVELOPMENT_TYPES.length() && entry.startsWith(DEVELOPMENT_TYPES)
                    && entry.indexOf('/', DEVELOPMENT_TYPES.length()) < 0) {
                    names.add(entry.substring(DEVELOPMENT_TYPES.length()));
                }
            }
        }
    }

    private static Optional<Class<?>> load(ClassLoader classLoader, String name) {
        try {
            return Optional.of(Class.forName(name, false, classLoader));
        } catch (ClassNotFoundException | LinkageError _) {
            // a type of the index whose dependencies are missing: development mode cannot read it either
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private Set<Class<? extends Component>> componentsWith(Class<? extends Annotation> annotation) {
        Set<Class<? extends Component>> types = new LinkedHashSet<>();
        for (Class<?> type : typesWith(annotation)) {
            if (Component.class.isAssignableFrom(type)) {
                types.add((Class<? extends Component>) type);
            }
        }
        return Collections.unmodifiableSet(types);
    }

    private Set<Class<?>> typesWith(Class<? extends Annotation> annotation) {
        Set<Class<?>> types = new LinkedHashSet<>();
        for (BeanDefinition<?> definition : beanContext.getBeanDefinitions(Qualifiers.byStereotype(annotation))) {
            Class<?> type = targetType(definition);
            if (isSearched(type)) {
                types.add(type);
            }
        }
        return Collections.unmodifiableSet(types);
    }

    private Set<Class<?>> typesOf(Class<?> type) {
        Set<Class<?>> types = new LinkedHashSet<>();
        for (BeanDefinition<?> definition : beanContext.getBeanDefinitions(type)) {
            Class<?> target = targetType(definition);
            if (isSearched(target)) {
                types.add(target);
            }
        }
        return Collections.unmodifiableSet(types);
    }

    private static Class<?> targetType(BeanDefinition<?> definition) {
        return definition instanceof ProxyBeanDefinition<?> proxy ? proxy.getTargetType() : definition.getBeanType();
    }

    private boolean isSearched(Class<?> type) {
        String packageName = type.getPackageName();
        if (!allowedPackages.isEmpty() && allowedPackages.stream().noneMatch(allowed -> isInPackage(packageName, allowed))) {
            return false;
        }
        return blockedPackages.stream().noneMatch(blocked -> isInPackage(packageName, blocked));
    }

    private static boolean isInPackage(String packageName, String parent) {
        return packageName.equals(parent) || packageName.startsWith(parent + ".");
    }
}
