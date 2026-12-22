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

import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Executable;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Value;
import io.micronaut.core.annotation.AnnotationMetadata;
import io.micronaut.core.annotation.AnnotationUtil;
import io.micronaut.inject.annotation.AbstractAnnotationMetadataBuilder;
import io.micronaut.inject.ast.ClassElement;
import io.micronaut.inject.ast.ElementQuery;
import io.micronaut.inject.ast.MethodElement;
import io.micronaut.inject.processing.BeanDefinitionCreatorFactory;
import io.micronaut.inject.visitor.VisitorContext;

import java.util.List;
import java.util.stream.Stream;

/**
 * Tells the classes that Micronaut makes beans itself.
 *
 * <p>Micronaut processes every class in Kotlin, Groovy and Python. In Java, it only processes the classes that have, on
 * themselves or on a member they declare, an annotation that it knows. A class whose only annotation is a scope of another
 * library, or that inherits what is injected into it, qualifies as a bean but gets no definition.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class ProcessedClasses {

    private static final String PROCESSING_ANNOTATIONS = "micronaut.processing.annotations";

    /**
     * The packages whose annotations the Java processor of Micronaut processes.
     */
    private static final List<String> PACKAGES = List.of("jakarta.inject.", "javax.inject.", "io.micronaut.");

    /**
     * The annotations that make the Java processor of Micronaut process the annotations they are on.
     */
    private static final List<String> STEREOTYPES = List.of(
        AnnotationUtil.QUALIFIER,
        AnnotationUtil.SINGLETON,
        AnnotationUtil.INJECT,
        AnnotationUtil.POST_CONSTRUCT,
        AnnotationUtil.PRE_DESTROY,
        AnnotationUtil.ANN_AROUND,
        AnnotationUtil.ANN_INTERCEPTOR_BINDINGS,
        AnnotationUtil.ANN_INTERCEPTOR_BINDING,
        AnnotationUtil.ANN_INTRODUCTION,
        Bean.class.getName(),
        Replaces.class.getName(),
        Value.class.getName(),
        Property.class.getName(),
        Executable.class.getName()
    );

    private ProcessedClasses() {
    }

    /**
     * @param element A concrete class
     * @param context The visitor context
     * @return Whether Micronaut creates the bean definition of the class
     */
    static boolean hasBeanDefinition(ClassElement element, VisitorContext context) {
        if (element.hasStereotype(Bean.class)) {
            return true;
        }
        return BeanDefinitionCreatorFactory.mayProduce(element)
            && (context.getLanguage() != VisitorContext.Language.JAVA || isProcessedInJava(element, context));
    }

    private static boolean isProcessedInJava(ClassElement element, VisitorContext context) {
        Stream<MethodElement> methods = Stream.concat(
            element.getEnclosedElements(ElementQuery.ALL_METHODS.onlyDeclared()).stream(),
            element.getEnclosedElements(ElementQuery.CONSTRUCTORS).stream());
        Stream<AnnotationMetadata> members = Stream.concat(
            element.getEnclosedElements(ElementQuery.ALL_FIELDS.onlyDeclared()).stream(),
            methods.flatMap(method -> Stream.concat(Stream.of(method), Stream.of(method.getParameters()))));
        return Stream.concat(Stream.of(element, element.getPackage()), members)
            .flatMap(metadata -> metadata.getAnnotationNames().stream())
            .distinct()
            .anyMatch(name -> isProcessedAnnotation(name, context));
    }

    private static boolean isProcessedAnnotation(String name, VisitorContext context) {
        for (String prefix : PACKAGES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        if (AbstractAnnotationMetadataBuilder.getMappedAnnotationNames().contains(name) || isConfigured(name, context)) {
            return true;
        }
        return context.getClassElement(name)
            .filter(annotation -> STEREOTYPES.stream().anyMatch(annotation::hasStereotype))
            .isPresent();
    }

    /**
     * @return Whether the build adds the annotation, or its package, to those that Micronaut processes
     */
    private static boolean isConfigured(String name, VisitorContext context) {
        String patterns = context.getOptions().get(PROCESSING_ANNOTATIONS);
        if (patterns == null) {
            return false;
        }
        for (String pattern : patterns.split(",")) {
            if (pattern.endsWith(".*") ? name.startsWith(pattern.substring(0, pattern.length() - 1)) : name.equals(pattern)) {
                return true;
            }
        }
        return false;
    }
}
