package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.router.ParentLayout;

/**
 * A layout without an annotation of Micronaut, which inherits what is injected into it.
 */
@ParentLayout(InjectedLayout.class)
public class InheritingLayout extends BaseLayout {
}
