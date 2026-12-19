package io.micronaut.vaadin.servlet;

import io.micronaut.context.ApplicationContext;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.vaadin.startup.VaadinStartup;
import io.micronaut.vaadin.startup.VaadinTypeIndex;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code vaadin.url-mapping} must be {@code /*}, {@code /}, or a prefix ending with {@code /*}.
 */
class UrlMappingValidationTest {

    @Test
    void invalidUrlMappingIsRejectedBeforeStartup() {
        try (ApplicationContext context = ApplicationContext.builder().start()) {
            VaadinConfigurationProperties properties = new VaadinConfigurationProperties() {
                @Override
                public String getUrlMapping() {
                    return "/ui";
                }
            };
            VaadinStartup startup = new VaadinStartup(context, new VaadinTypeIndex(context, properties));
            VaadinServletInitializer initializer = new VaadinServletInitializer(context, properties, startup);
            ServletContext servletContext = (ServletContext) Proxy.newProxyInstance(
                ServletContext.class.getClassLoader(),
                new Class<?>[] {ServletContext.class},
                (proxy, method, args) -> null
            );

            assertThrows(IllegalArgumentException.class, () -> initializer.onStartup(Set.of(), servletContext));
        }
    }
}
