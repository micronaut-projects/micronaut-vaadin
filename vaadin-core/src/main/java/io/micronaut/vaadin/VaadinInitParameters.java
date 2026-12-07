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
package io.micronaut.vaadin;

import com.vaadin.flow.internal.FrontendUtils;
import com.vaadin.flow.server.InitParameters;
import io.micronaut.core.annotation.Internal;
import io.micronaut.core.naming.NameUtils;
import io.micronaut.core.value.PropertyResolver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads Vaadin's initialization parameters from the application configuration, under the {@code vaadin}
 * prefix: {@code vaadin.production-mode} sets {@code productionMode}, and {@code vaadin.productionMode}
 * works too.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class VaadinInitParameters {

    // listed rather than read by reflection, which a native image does not allow without metadata: a test checks the
    // list against the constants of the Vaadin version in use
    @SuppressWarnings("deprecation")
    static final List<String> NAMES = List.of(
        // where development mode finds the frontend sources and writes generated files
        FrontendUtils.PROJECT_BASEDIR,
        InitParameters.UI_PARAMETER,
        InitParameters.SERVLET_PARAMETER_PRODUCTION_MODE,
        InitParameters.SERVLET_PARAMETER_INITIAL_UIDL,
        InitParameters.SERVLET_PARAMETER_REUSE_DEV_SERVER,
        InitParameters.SERVLET_PARAMETER_REQUEST_TIMING,
        InitParameters.SERVLET_PARAMETER_DISABLE_XSRF_PROTECTION,
        InitParameters.SERVLET_PARAMETER_HEARTBEAT_INTERVAL,
        InitParameters.SERVLET_PARAMETER_WEB_COMPONENT_DISCONNECT,
        InitParameters.SERVLET_PARAMETER_CLOSE_IDLE_SESSIONS,
        InitParameters.SERVLET_PARAMETER_PUSH_MODE,
        InitParameters.SERVLET_PARAMETER_SESSION_LOCK_CHECK_STRATEGY,
        InitParameters.SERVLET_PARAMETER_PUSH_SERVLET_MAPPING,
        InitParameters.SERVLET_PARAMETER_SYNC_ID_CHECK,
        InitParameters.SERVLET_PARAMETER_SEND_URLS_AS_PARAMETERS,
        InitParameters.SERVLET_PARAMETER_FRAME_OPTIONS,
        InitParameters.SERVLET_PARAMETER_PUSH_SUSPEND_TIMEOUT_LONGPOLLING,
        InitParameters.SERVLET_PARAMETER_MAX_MESSAGE_SUSPEND_TIMEOUT,
        InitParameters.SERVLET_PARAMETER_MAX_REQUEST_BODY_SIZE,
        InitParameters.SERVLET_PARAMETER_JSBUNDLE,
        InitParameters.SERVLET_PARAMETER_POLYFILLS,
        InitParameters.NODE_VERSION,
        InitParameters.NODE_DOWNLOAD_ROOT,
        InitParameters.REACT_ENABLE,
        InitParameters.SERVLET_PARAMETER_BROTLI,
        InitParameters.SERVLET_PARAMETER_STATISTICS_JSON,
        InitParameters.SERVLET_PARAMETER_DEVMODE_TIMEOUT,
        InitParameters.SERVLET_PARAMETER_DEVMODE_VITE_OPTIONS,
        InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE,
        InitParameters.SERVLET_PARAMETER_DEVMODE_HOSTS_ALLOWED,
        InitParameters.SERVLET_PARAMETER_DEVMODE_REMOTE_ADDRESS_HEADER,
        InitParameters.SERVLET_PARAMETER_ENABLE_PNPM,
        InitParameters.SERVLET_PARAMETER_ENABLE_BUN,
        InitParameters.SERVLET_PARAMETER_DEVMODE_STATISTICS,
        InitParameters.SERVLET_PARAMETER_GLOBAL_PNPM,
        InitParameters.SERVLET_PARAMETER_DEVMODE_ENABLE_LIVE_RELOAD,
        InitParameters.SERVLET_PARAMETER_DEVMODE_ENABLE_DEV_TOOLS,
        InitParameters.APPLICATION_PARAMETER_DEVMODE_ENABLE_SERIALIZE_SESSION,
        InitParameters.APPLICATION_PARAMETER_DEVMODE_ENABLE_COMPONENT_TRACKER,
        InitParameters.FRONTEND_EXTRA_EXTENSIONS,
        InitParameters.I18N_PROVIDER,
        InitParameters.MENU_ACCESS_CONTROL,
        InitParameters.PAGE_TITLE_GENERATOR,
        InitParameters.DISABLE_AUTOMATIC_SERVLET_REGISTRATION,
        InitParameters.REQUIRE_HOME_NODE_EXECUTABLE,
        InitParameters.NODE_FOLDER,
        InitParameters.COMPILED_WEB_COMPONENTS_PATH,
        InitParameters.BUILD_FOLDER,
        InitParameters.ADDITIONAL_POSTINSTALL_PACKAGES,
        InitParameters.EXCLUDE_POSTINSTALL_PACKAGES,
        InitParameters.FRONTEND_HOTDEPLOY,
        InitParameters.FRONTEND_HOTDEPLOY_DEPENDENCIES,
        InitParameters.CI_BUILD,
        InitParameters.SKIP_DEV_BUNDLE_REBUILD,
        InitParameters.FORCE_PRODUCTION_BUILD,
        InitParameters.COMPRESS_BUNDLE,
        InitParameters.COMMERCIAL_WITH_BANNER,
        InitParameters.CLEAN_BUILD_FRONTEND_FILES,
        InitParameters.LAUNCH_BROWSER_DELAY,
        InitParameters.APPLICATION_IDENTIFIER,
        InitParameters.NPM_EXCLUDE_WEB_COMPONENTS,
        InitParameters.BROWSERLESS,
        InitParameters.MINIMUM_FRONTEND_PACKAGE_AGE_DAYS,
        InitParameters.URL_SAFE_SCHEMES,
        InitParameters.URL_SAFE_SCHEMES_LEGACY,
        InitParameters.THEMED_HTML
    );

    private VaadinInitParameters() {
    }

    /**
     * @param propertyResolver The application configuration
     * @return The Vaadin initialization parameters that the configuration sets, with the defaults of the integration
     */
    public static Map<String, String> from(PropertyResolver propertyResolver) {
        Map<String, String> parameters = new LinkedHashMap<>();
        for (String name : NAMES) {
            configuredValue(propertyResolver, name).ifPresent(value -> parameters.put(name, value));
        }
        // Development mode finds the frontend dependencies of the application from the types it is given, which
        // here are those of the compile-time index: the views, layouts and other entry points of the application,
        // not the components of the add-ons on the class path. It follows the classes they use, as a production
        // build does, rather than expect every class annotated with @JsModule or @NpmPackage
        parameters.putIfAbsent(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, "true");
        return parameters;
    }

    private static Optional<String> configuredValue(PropertyResolver propertyResolver, String initParameter) {
        String property = VaadinConfigurationProperties.PREFIX + "." + initParameter;
        Optional<String> value = propertyResolver.getProperty(hyphenate(property), String.class);
        return value.isPresent() ? value : propertyResolver.getProperty(property, String.class);
    }

    private static String hyphenate(String property) {
        List<String> segments = new ArrayList<>();
        for (String segment : property.split("\\.")) {
            segments.add(NameUtils.hyphenate(segment));
        }
        return String.join(".", segments);
    }
}
