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

import io.micronaut.context.annotation.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration of the Vaadin integration, read from the {@code vaadin} prefix.
 *
 * <p>The property names match those of Vaadin's Spring Boot integration, so that the Vaadin
 * documentation applies unchanged.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@ConfigurationProperties(VaadinConfigurationProperties.PREFIX)
public class VaadinConfigurationProperties {

    /**
     * The configuration prefix.
     */
    public static final String PREFIX = "vaadin";

    /**
     * The default URL mapping of the Vaadin servlet.
     */
    public static final String DEFAULT_URL_MAPPING = "/*";

    /**
     * Whether the Vaadin servlet supports asynchronous requests by default.
     */
    public static final boolean DEFAULT_ASYNC_SUPPORTED = true;

    /**
     * Whether the Vaadin servlet is loaded on startup by default.
     */
    public static final boolean DEFAULT_LOAD_ON_STARTUP = true;

    /**
     * The default executor name used by the Netty runtime to run blocking Vaadin work.
     */
    public static final String DEFAULT_EXECUTOR = "blocking";

    private String urlMapping = DEFAULT_URL_MAPPING;
    private boolean asyncSupported = DEFAULT_ASYNC_SUPPORTED;
    private boolean loadOnStartup = DEFAULT_LOAD_ON_STARTUP;
    private String executor = DEFAULT_EXECUTOR;
    private List<String> allowedPackages = new ArrayList<>();
    private List<String> blockedPackages = new ArrayList<>();
    private List<String> excludeUrls = new ArrayList<>();

    /**
     * @return The URL mapping of the Vaadin servlet
     */
    public String getUrlMapping() {
        return urlMapping;
    }

    /**
     * The URL mapping of the Vaadin servlet. Default value: {@value #DEFAULT_URL_MAPPING}. Either {@code /*} or
     * {@code /}, for Vaadin to serve the root of the application, or a path prefix ending in {@code /*}, such as
     * {@code /ui/*}.
     *
     * @param urlMapping The URL mapping
     * @throws IllegalArgumentException If the mapping is none of these forms, such as an exact path
     */
    public void setUrlMapping(String urlMapping) {
        if (!isSupportedUrlMapping(urlMapping)) {
            throw new IllegalArgumentException("Unsupported vaadin.url-mapping '" + urlMapping
                + "': use /* or / to serve the root of the application, or a path prefix such as /ui/*");
        }
        this.urlMapping = urlMapping;
    }

    private static boolean isSupportedUrlMapping(String urlMapping) {
        if ("/".equals(urlMapping) || DEFAULT_URL_MAPPING.equals(urlMapping)) {
            return true;
        }
        return urlMapping.length() > 2 && urlMapping.startsWith("/") && urlMapping.endsWith("/*")
            && urlMapping.indexOf('*') == urlMapping.length() - 1 && !urlMapping.startsWith("//");
    }

    /**
     * @return Whether the Vaadin servlet supports asynchronous requests
     */
    public boolean isAsyncSupported() {
        return asyncSupported;
    }

    /**
     * Whether the Vaadin servlet supports asynchronous requests, which push needs. Default value: {@value #DEFAULT_ASYNC_SUPPORTED}.
     *
     * @param asyncSupported Whether asynchronous requests are supported
     */
    public void setAsyncSupported(boolean asyncSupported) {
        this.asyncSupported = asyncSupported;
    }

    /**
     * @return Whether the Vaadin servlet is loaded on startup
     */
    public boolean isLoadOnStartup() {
        return loadOnStartup;
    }

    /**
     * Whether the Vaadin servlet is loaded on startup instead of on the first request. Default value: {@value #DEFAULT_LOAD_ON_STARTUP}.
     *
     * @param loadOnStartup Whether to load on startup
     */
    public void setLoadOnStartup(boolean loadOnStartup) {
        this.loadOnStartup = loadOnStartup;
    }

    /**
     * @return The packages searched for Vaadin types
     */
    public List<String> getAllowedPackages() {
        return allowedPackages;
    }

    /**
     * The packages searched for Vaadin types such as routes. Empty means all packages.
     *
     * @param allowedPackages The allowed packages
     */
    public void setAllowedPackages(List<String> allowedPackages) {
        this.allowedPackages = allowedPackages;
    }

    /**
     * @return The packages never searched for Vaadin types
     */
    public List<String> getBlockedPackages() {
        return blockedPackages;
    }

    /**
     * The packages never searched for Vaadin types.
     *
     * @param blockedPackages The blocked packages
     */
    public void setBlockedPackages(List<String> blockedPackages) {
        this.blockedPackages = blockedPackages;
    }

    /**
     * @return The URL patterns that Vaadin does not handle
     */
    public List<String> getExcludeUrls() {
        return excludeUrls;
    }

    /**
     * The URL patterns that Vaadin does not handle when it is mapped to the root, so that other routes and static resources keep working.
     *
     * @param excludeUrls The excluded URL patterns
     */
    public void setExcludeUrls(List<String> excludeUrls) {
        this.excludeUrls = excludeUrls;
    }

    /**
     * @return The name of the executor used by the Netty runtime for Vaadin requests and push
     * @since 1.0.0
     */
    public String getExecutor() {
        return executor;
    }

    /**
     * The name of the executor used by the Netty runtime to run Vaadin requests and push handlers, which
     * block while holding session locks. Default value: {@value #DEFAULT_EXECUTOR}.
     *
     * @param executor The executor bean name
     * @throws IllegalArgumentException If the executor name is blank
     * @since 1.0.0
     */
    public void setExecutor(String executor) {
        if (executor.isBlank()) {
            throw new IllegalArgumentException("vaadin.executor must not be blank");
        }
        this.executor = executor;
    }
}
