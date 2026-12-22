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
package io.micronaut.vaadin.processor;

import io.micronaut.core.annotation.Internal;
import io.micronaut.core.annotation.Vetoed;
import io.micronaut.inject.ast.ClassElement;
import io.micronaut.inject.processing.BeanDefinitionCreatorFactory;
import io.micronaut.inject.utils.BeanInjectionUtils;
import io.micronaut.inject.visitor.TypeElementVisitor;
import io.micronaut.inject.visitor.VisitorContext;
import io.micronaut.inject.writer.BeanDefinitionWriter;
import io.micronaut.inject.writer.GeneratedFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Makes the concrete classes that Vaadin instantiates through its {@code Instantiator} into beans:
 * error views, the application shell and web component exporters. A class carrying an annotation that Vaadin only
 * accepts on the application shell becomes a bean too, so that Vaadin's validation sees it. Views and layouts are handled by
 * {@link RouteAnnotationMapper} and {@link LayoutAnnotationMapper}.
 *
 * <p>The bean definitions double as the index of Vaadin types that replaces the classpath scanning of
 * a servlet container.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class VaadinTypeVisitor implements TypeElementVisitor<Object, Object> {

    /**
     * The names of the classes that qualify as beans, for which Micronaut creates a definition if it processes them.
     */
    private final Set<String> possibleBeans = new LinkedHashSet<>();
    private boolean finalRound;

    @Override
    public VisitorKind getVisitorKind() {
        return VisitorKind.ISOLATING;
    }

    @Override
    public void visitClass(ClassElement element, VisitorContext context) {
        if (element.hasAnnotation(Vetoed.class) || element.getPackage().hasAnnotation(Vetoed.class)) {
            // a class that the bean processor of Micronaut skips: vetoed itself, such as the Java class of a Python
            // class, which the Python compiler visits as a class of its own, or in a vetoed package
            return;
        }
        if (isDevelopmentType(element)) {
            // an index for development mode, which reads the frontend dependencies of every component, bean or not
            context.visitMetaInfFile(VaadinTypeNames.DEVELOPMENT_TYPES + element.getName(), element).ifPresent(file -> writeEntry(file, element.getName()));
        }
        // records too: one can implement a Vaadin interface, such as the application shell
        if (element.isAbstract() || element.isInterface() || element.isEnum() || !isInstantiatedByVaadin(element)) {
            return;
        }
        if (!BeanDefinitionCreatorFactory.mayProduce(element)) {
            addBean(element, context);
        } else if (context.getLanguage() == VisitorContext.Language.JAVA) {
            // a bean for its scope, its qualifier, its advice or what is injected into it, if Micronaut processes the class:
            // see finish
            possibleBeans.add(element.getName());
        }
        // in the other languages Micronaut processes every class, and creates the definition. A second one would make the
        // lookup of the bean ambiguous
    }

    /**
     * Called in the final round, before {@link #finish(VisitorContext)}. What is written for a class still follows from
     * that class alone, so the visitor does not aggregate the compilation: it only waits for its end.
     */
    @Override
    public void finishCompilation(VisitorContext context) {
        finalRound = true;
    }

    /**
     * Creates the definitions that Micronaut did not. In Java, it only processes the classes with an annotation it knows,
     * which depends on the options of the compiler, on the other visitors, and on the annotations of the package when it is
     * compiled together with the class. A layout whose only annotation is a scope of another library, or that inherits what
     * is injected into it, may qualify as a bean and yet get no definition. By the final round every definition of
     * Micronaut is written.
     *
     * <p>Micronaut writes a definition of the final round without the class it follows from, which turns off the incremental
     * annotation processing of Gradle. An annotation of Micronaut on the class, such as {@code @Bean}, avoids it.</p>
     */
    @Override
    public void finish(VisitorContext context) {
        if (!finalRound) {
            return;
        }
        for (String name : possibleBeans) {
            context.getClassElement(name)
                .filter(element -> context.getClassElement(definitionName(element)).isEmpty())
                .ifPresent(element -> addBean(element, context));
        }
        possibleBeans.clear();
    }

    /**
     * @param element A class
     * @return The name of the bean definition that Micronaut creates for it
     */
    private static String definitionName(ClassElement element) {
        String simpleName = element.getSimpleName();
        return element.getPackageName() + "." + (simpleName.startsWith("$") ? "" : "$") + simpleName + BeanDefinitionWriter.CLASS_SUFFIX;
    }

    private static void addBean(ClassElement element, VisitorContext context) {
        if (BeanInjectionUtils.findBeanConstructor(element).isEmpty()) {
            context.warn("Vaadin cannot create " + element.getName() + ", which has no accessible constructor: it is not made a bean", element);
            return;
        }
        // the visitor creates the definition of a class that is no bean on its own, with what it inherits to be injected
        context.registerBean(element, element).inject();
    }

    /**
     * @param element A class
     * @return Whether Vaadin creates instances of it, or validates it: a view, an error view, a layout, the application
     * shell, a class with an annotation of the shell, or a web component exporter
     */
    private static boolean isInstantiatedByVaadin(ClassElement element) {
        if (element.hasAnnotation(VaadinTypeNames.ROUTE_ALIAS) || element.hasAnnotation(VaadinTypeNames.ROUTE_ALIASES)) {
            return true;
        }
        for (String annotation : VaadinTypeNames.SHELL_ANNOTATIONS) {
            if (element.hasAnnotation(annotation)) {
                return true;
            }
        }
        for (String type : VaadinTypeNames.INSTANTIATED_INTERFACES) {
            if (element.isAssignable(type)) {
                return true;
            }
        }
        return false;
    }

    private static void writeEntry(GeneratedFile file, String type) {
        try (Writer writer = file.openWriter()) {
            // the name of the file is the entry: its content names the type too, for whoever reads it
            writer.write(type);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the index entry " + file.getName(), e);
        }
    }

    private static boolean isDevelopmentType(ClassElement element) {
        if (element.isEnum()) {
            return false;
        }
        for (String annotation : VaadinTypeNames.DEVELOPMENT_ANNOTATIONS) {
            if (element.hasAnnotation(annotation)) {
                return true;
            }
        }
        for (String type : VaadinTypeNames.DEVELOPMENT_SUPERTYPES) {
            if (element.isAssignable(type)) {
                return true;
            }
        }
        return false;
    }
}
