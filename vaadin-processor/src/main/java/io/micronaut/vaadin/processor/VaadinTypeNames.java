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

import java.util.List;

/**
 * Names of the Vaadin types that the processor turns into beans. The processor does not depend on
 * Vaadin, so the types are referenced by name.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
final class VaadinTypeNames {

    static final String ROUTE = "com.vaadin.flow.router.Route";
    static final String ROUTE_ALIAS = "com.vaadin.flow.router.RouteAlias";
    static final String ROUTE_ALIASES = "com.vaadin.flow.router.RouteAlias$Container";
    static final String LAYOUT = "com.vaadin.flow.router.Layout";

    /**
     * Interfaces whose concrete implementations Vaadin instantiates: error views, layouts, the application
     * shell and web component exporters.
     */
    static final List<String> INSTANTIATED_INTERFACES = List.of(
        "com.vaadin.flow.router.HasErrorParameter",
        "com.vaadin.flow.router.RouterLayout",
        "com.vaadin.flow.component.page.AppShellConfigurator",
        "com.vaadin.flow.component.WebComponentExporter",
        "com.vaadin.flow.component.WebComponentExporterFactory"
    );

    /**
     * Annotations that Vaadin only accepts on the application shell, or on a web component exporter. A class carrying
     * one becomes a bean, so that it is in the index of Vaadin types and Vaadin's validation reports a misplaced one.
     */
    static final List<String> SHELL_ANNOTATIONS = List.of(
        "com.vaadin.flow.component.page.Viewport",
        "com.vaadin.flow.component.page.BodySize",
        "com.vaadin.flow.component.page.Inline",
        "com.vaadin.flow.component.page.Inline$Container",
        "com.vaadin.flow.component.page.Meta",
        "com.vaadin.flow.component.page.Meta$Container",
        "com.vaadin.flow.component.page.Push",
        "com.vaadin.flow.component.page.ColorScheme",
        "com.vaadin.flow.server.PWA",
        "com.vaadin.flow.theme.Theme",
        "com.vaadin.flow.theme.NoTheme"
    );

    /**
     * The directory below META-INF of the index of the types of the application that Vaadin's development mode handles:
     * it reads the frontend dependencies of the application from them. One file per type, named after the binary name of
     * the type, which holds that name too. Not a Micronaut service descriptor: the native image registers every type of
     * those for reflective instantiation, and a component may have no constructor without parameters.
     */
    static final String DEVELOPMENT_TYPES = "micronaut-vaadin/development-types/";

    /**
     * The supertypes that the development mode listener of Vaadin handles, as a servlet container passes them.
     */
    static final List<String> DEVELOPMENT_SUPERTYPES = List.of(
        "com.vaadin.flow.component.Component",
        "com.vaadin.flow.component.ComponentEvent",
        "com.vaadin.flow.internal.Template",
        "com.vaadin.flow.server.UIInitListener",
        "com.vaadin.flow.server.VaadinServiceInitListener",
        "com.vaadin.flow.component.WebComponentExporter",
        "com.vaadin.flow.component.WebComponentExporterFactory",
        "com.vaadin.flow.router.HasErrorParameter",
        "com.vaadin.flow.component.page.AppShellConfigurator",
        "com.vaadin.flow.server.frontend.TypeScriptBootstrapModifier",
        "com.vaadin.base.devserver.DevToolsMessageHandler"
    );

    /**
     * The annotations that the development mode listener of Vaadin handles.
     */
    static final List<String> DEVELOPMENT_ANNOTATIONS = List.of(
        ROUTE,
        LAYOUT,
        "com.vaadin.flow.component.dependency.NpmPackage",
        "com.vaadin.flow.component.dependency.NpmPackage$Container",
        "com.vaadin.flow.component.dependency.JsModule",
        "com.vaadin.flow.component.dependency.JsModule$Container",
        "com.vaadin.flow.component.dependency.CssImport",
        "com.vaadin.flow.component.dependency.CssImport$Container",
        "com.vaadin.flow.component.dependency.JavaScript",
        "com.vaadin.flow.component.dependency.JavaScript$Container",
        "com.vaadin.flow.component.dependency.StyleSheet",
        "com.vaadin.flow.component.dependency.StyleSheet$Container",
        "com.vaadin.flow.js.JsDefinition",
        "com.vaadin.flow.js.JsDefinitionImport",
        "com.vaadin.flow.js.JsDefinitionImport$Container",
        "com.vaadin.flow.js.JsStringFallback",
        "com.vaadin.flow.theme.Theme",
        "com.vaadin.flow.theme.NoTheme",
        "com.vaadin.flow.server.PWA",
        "com.vaadin.flow.server.LoadDependenciesOnStartup"
    );

    private VaadinTypeNames() {
    }
}
