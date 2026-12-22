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
import io.micronaut.inject.utils.BeanInjectionUtils;
import io.micronaut.inject.visitor.TypeElementVisitor;
import io.micronaut.inject.visitor.VisitorContext;
import io.micronaut.inject.writer.GeneratedFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;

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
        if (ProcessedClasses.hasBeanDefinition(element, context)) {
            // already a bean: annotated as one, or one for its scope, its qualifier, its advice or what is injected into
            // it. A second definition would make its lookup ambiguous
            return;
        }
        if (BeanInjectionUtils.findBeanConstructor(element).isEmpty()) {
            context.warn("Vaadin cannot create " + element.getName() + ", which has no accessible constructor: it is not made a bean", element);
            return;
        }
        // a class needs an annotation to become a bean on its own: the visitor creates its definition instead, with what the
        // class inherits to be injected
        element.addAssociatedBean(element).inject();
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
