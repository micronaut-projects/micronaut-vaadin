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

import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.server.InitParameters;
import com.vaadin.flow.server.ServiceException;
import com.vaadin.flow.server.VaadinServlet;
import com.vaadin.flow.server.VaadinServletService;
import io.micronaut.context.ApplicationContext;
import io.micronaut.core.naming.NameUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.Serial;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * The Vaadin servlet of Micronaut. It creates a {@link MicronautVaadinServletService} and reads Vaadin's
 * initialization parameters from the application configuration under the {@code vaadin} prefix: for
 * example {@code vaadin.production-mode} sets {@code productionMode}.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
public class MicronautVaadinServlet extends VaadinServlet {

    // listed rather than read by reflection, which a native image does not allow without metadata: a test checks the
    // list against the constants of the Vaadin version in use
    @SuppressWarnings("deprecation")
    static final List<String> INIT_PARAMETERS = List.of(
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

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient ApplicationContext applicationContext;
    private final boolean rootMapping;

    /**
     * @param applicationContext The application context
     */
    public MicronautVaadinServlet(ApplicationContext applicationContext) {
        this(applicationContext, false);
    }

    /**
     * @param applicationContext The application context
     * @param rootMapping        Whether Vaadin serves the root of the application, receiving its requests by forwarding
     */
    public MicronautVaadinServlet(ApplicationContext applicationContext, boolean rootMapping) {
        this.applicationContext = applicationContext;
        this.rootMapping = rootMapping;
    }

    /**
     * @return The application context
     */
    public ApplicationContext getApplicationContext() {
        return applicationContext;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        super.service(rootMapping && request.getPathInfo() == null ? new RootMappedRequest(request) : request, response);
    }

    @Override
    protected VaadinServletService createServletService(DeploymentConfiguration deploymentConfiguration) throws ServiceException {
        MicronautVaadinServletService service = new MicronautVaadinServletService(this, deploymentConfiguration, applicationContext);
        service.init();
        return service;
    }

    @Override
    protected DeploymentConfiguration createDeploymentConfiguration(Properties initParameters) {
        Properties properties = new Properties();
        properties.putAll(initParameters);
        for (String name : INIT_PARAMETERS) {
            configuredValue(name).ifPresent(value -> properties.put(name, value));
        }
        return super.createDeploymentConfiguration(properties);
    }

    private Optional<String> configuredValue(String initParameter) {
        String property = VaadinConfigurationProperties.PREFIX + "." + initParameter;
        Optional<String> value = applicationContext.getProperty(hyphenate(property), String.class);
        return value.isPresent() ? value : applicationContext.getProperty(property, String.class);
    }

    private static String hyphenate(String property) {
        List<String> segments = new ArrayList<>();
        for (String segment : property.split("\\.")) {
            segments.add(NameUtils.hyphenate(segment));
        }
        return String.join(".", segments);
    }

    /**
     * A request forwarded to a root-mapped Vaadin servlet: Vaadin expects the path of the request as its path info.
     */
    private static final class RootMappedRequest extends HttpServletRequestWrapper {

        RootMappedRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public String getServletPath() {
            return "";
        }

        /**
         * @return The decoded path of the request within the application, without path parameters, as the
         * container maps it to a servlet
         */
        @Override
        public String getPathInfo() {
            String pathInfo = super.getPathInfo();
            String path = pathInfo == null ? super.getServletPath() : super.getServletPath() + pathInfo;
            return path.isEmpty() ? "/" : path;
        }
    }
}
