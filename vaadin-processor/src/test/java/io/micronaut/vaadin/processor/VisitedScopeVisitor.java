package io.micronaut.vaadin.processor;

import io.micronaut.inject.visitor.TypeElementVisitor;

import java.util.Set;

/**
 * A visitor of another library, which asks for a scope of its own by name.
 */
public final class VisitedScopeVisitor implements TypeElementVisitor<Object, Object> {

    static final String ANNOTATION = "example.visited.VisitedScope";

    @Override
    public VisitorKind getVisitorKind() {
        return VisitorKind.ISOLATING;
    }

    @Override
    public Set<String> getSupportedAnnotationNames() {
        return Set.of(ANNOTATION);
    }
}
