package io.micronaut.vaadin.servlet.app;

import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;

/**
 * Enables push, so that the views can update the page from background threads.
 */
@Push
public class PushAppShell implements AppShellConfigurator {
}
