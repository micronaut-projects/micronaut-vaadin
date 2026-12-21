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
package io.micronaut.vaadin.servlet;

import com.vaadin.flow.server.Constants;
import com.vaadin.flow.server.VaadinServlet;
import io.micronaut.context.ApplicationContext;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.vaadin.MicronautVaadinServlet;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.vaadin.startup.VaadinStartup;
import io.micronaut.web.router.Router;
import io.micronaut.web.router.resource.StaticResourceResolver;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterRegistration;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContainerInitializer;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRegistration;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.atmosphere.cpr.ApplicationConfig;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Registers the Vaadin servlet with the servlet container and starts Vaadin with the types known at
 * compile time.
 *
 * <p>With the default URL mapping, {@code /*}, Vaadin serves the root of the application next to its
 * controllers: the servlet is mapped to {@value #ROOT_MAPPING_SERVLET_PATH}, and the {@link VaadinRootFilter}
 * forwards it the requests that no route, static resource or excluded URL handles.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Singleton
public class VaadinServletInitializer implements ServletContainerInitializer {

    /**
     * The name of the Vaadin servlet.
     */
    public static final String SERVLET_NAME = "vaadinServlet";

    /**
     * The mapping of the Vaadin servlet when Vaadin serves the root of the application.
     */
    public static final String ROOT_MAPPING_SERVLET_PATH = "/vaadinServlet/*";

    private static final String PATH_SEPARATOR = "/";

    private final ApplicationContext applicationContext;
    private final VaadinConfigurationProperties configuration;
    private final VaadinStartup startup;
    private final HttpServerConfiguration serverConfiguration;

    /**
     * Creates the initializer with the HTTP server configuration of the application context, or the default one
     * when the context has none.
     *
     * @param applicationContext The application context
     * @param configuration      The Vaadin configuration
     * @param startup            Starts Vaadin
     */
    public VaadinServletInitializer(ApplicationContext applicationContext,
                                    VaadinConfigurationProperties configuration,
                                    VaadinStartup startup) {
        this(applicationContext, configuration, startup,
            applicationContext.findBean(HttpServerConfiguration.class).orElseGet(HttpServerConfiguration::new));
    }

    /**
     * @param applicationContext  The application context
     * @param configuration       The Vaadin configuration
     * @param startup             Starts Vaadin
     * @param serverConfiguration The HTTP server configuration
     */
    @Inject
    public VaadinServletInitializer(ApplicationContext applicationContext,
                                    VaadinConfigurationProperties configuration,
                                    VaadinStartup startup,
                                    HttpServerConfiguration serverConfiguration) {
        this.applicationContext = applicationContext;
        this.configuration = configuration;
        this.startup = startup;
        this.serverConfiguration = serverConfiguration;
    }

    @Override
    public void onStartup(Set<Class<?>> classes, ServletContext servletContext) throws ServletException {
        String mapping = configuration.getUrlMapping();
        boolean rootMapping = isRootMapping(mapping);
        if (!rootMapping && (!mapping.startsWith(PATH_SEPARATOR) || !mapping.endsWith("/*"))) {
            throw new IllegalArgumentException("vaadin.url-mapping must be /* or a path ending with /*, such as /ui/*: " + mapping);
        }
        startup.initialize(servletContext);
        ServletRegistration.Dynamic registration = servletContext.addServlet(SERVLET_NAME, new MicronautVaadinServlet(applicationContext, rootMapping));
        registration.setAsyncSupported(configuration.isAsyncSupported());
        registration.setLoadOnStartup(configuration.isLoadOnStartup() ? 1 : -1);
        MultipartConfigElement multipartConfig = multipartConfig(serverConfiguration);
        if (multipartConfig != null) {
            registration.setMultipartConfig(multipartConfig);
        }
        String pushPath;
        if (rootMapping) {
            addMapping(registration, ROOT_MAPPING_SERVLET_PATH);
            registration.setInitParameter(VaadinServlet.INTERNAL_VAADIN_SERVLET_VITE_DEV_MODE_FRONTEND_PATH, "");
            pushPath = PATH_SEPARATOR + Constants.PUSH_MAPPING;
        } else {
            // the frontend resources live under /VAADIN whatever the mapping of the views
            addMapping(registration, mapping, PATH_SEPARATOR + Constants.VAADIN_MAPPING + "*");
            pushPath = mapping.substring(0, mapping.length() - 2) + PATH_SEPARATOR + Constants.PUSH_MAPPING;
        }
        registration.setInitParameter(ApplicationConfig.JSR356_MAPPING_PATH, pushPath);

        // the filters of the Vaadin servlet, for its own requests and for those forwarded to it, in the order of
        // getBeansOfType: by the order of an Ordered bean, or else the @Order of its bean definition
        Collection<VaadinServletFilter> filters = applicationContext.getBeansOfType(VaadinServletFilter.class);
        int filterIndex = 0;
        for (VaadinServletFilter filter : filters) {
            HttpFilter servletFilter = new HttpFilter() {
                @Override
                protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
                    filter.doFilter(request, response, chain);
                }
            };
            // by position as well as by class: several beans may share an implementation
            String filterName = SERVLET_NAME + ":" + filterIndex++ + ":" + filter.getClass().getName();
            FilterRegistration.Dynamic filterRegistration = servletContext.addFilter(filterName, servletFilter);
            if (filterRegistration == null) {
                throw new ServletException("Cannot register the filter " + filterName + " of the Vaadin servlet: another filter has the name");
            }
            filterRegistration.setAsyncSupported(true);
            filterRegistration.addMappingForServletNames(EnumSet.of(DispatcherType.REQUEST, DispatcherType.FORWARD, DispatcherType.ASYNC), true, SERVLET_NAME);
        }

        if (rootMapping) {
            Optional<StaticResourceResolver> staticResources = applicationContext.findBean(StaticResourceResolver.class);
            VaadinRootFilter filter = new VaadinRootFilter(
                applicationContext.getBean(Router.class),
                staticResources.orElse(StaticResourceResolver.EMPTY),
                configuration.getExcludeUrls()
            );
            FilterRegistration.Dynamic filterRegistration = servletContext.addFilter(VaadinRootFilter.NAME, filter);
            filterRegistration.setAsyncSupported(true);
            filterRegistration.addMappingForUrlPatterns(EnumSet.of(DispatcherType.REQUEST), true, "/*");
        }
    }

    /**
     * Maps the Vaadin servlet. The container installs none of the patterns when another servlet owns one of them,
     * so that the startup fails rather than leave Vaadin unreachable.
     */
    static void addMapping(ServletRegistration registration, String... patterns) throws ServletException {
        Set<String> conflicts = registration.addMapping(patterns);
        if (!conflicts.isEmpty()) {
            throw new ServletException("Cannot map the Vaadin servlet to " + String.join(", ", patterns)
                + ": another servlet is mapped to " + String.join(", ", conflicts)
                + ". Change vaadin.url-mapping, or the mapping of the other servlet");
        }
    }

    /**
     * The multipart configuration of the Vaadin servlet, from the HTTP server configuration: none when
     * {@code micronaut.server.multipart.enabled} is false. Multipart is enabled when the property is unset, as for
     * the Micronaut servlet.
     */
    /**
     * @return The HTTP server configuration the initializer applies to the Vaadin servlet
     */
    HttpServerConfiguration serverConfiguration() {
        return serverConfiguration;
    }

    static @Nullable MultipartConfigElement multipartConfig(HttpServerConfiguration serverConfiguration) {
        HttpServerConfiguration.MultipartConfiguration multipart = serverConfiguration.getMultipart();
        if (!multipart.getEnabled().orElse(true)) {
            return null;
        }
        String location = multipart.getLocation().map(File::getAbsolutePath).orElse("");
        long maxFileSize = multipart.getMaxFileSize();
        long maxRequestSize = serverConfiguration.getMaxRequestSize();
        int threshold = (int) Math.clamp(multipart.getThreshold(), 0L, Integer.MAX_VALUE);
        return new MultipartConfigElement(location, maxFileSize, maxRequestSize, threshold);
    }

    private static boolean isRootMapping(String mapping) {
        return "/*".equals(mapping) || "/".equals(mapping);
    }
}
