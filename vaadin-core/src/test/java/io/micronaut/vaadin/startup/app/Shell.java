package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.component.page.AppShellConfigurator;

// a record: the processor makes it a bean as it does a class
public record Shell() implements AppShellConfigurator {
}
