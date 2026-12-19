package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every {@link VaadinServletFilter} bean filters the requests of Vaadin, including several beans of one class.
 */
@MicronautTest
@Property(name = "spec.name", value = "ServletFilterTest")
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
class ServletFilterTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    void namedFiltersOfTheSameClassAllRun() {
        HttpResponse<String> response = client.toBlocking().exchange("/", String.class);
        assertEquals("first", response.header("X-First"));
        assertEquals("second", response.header("X-Second"));
    }

    @Factory
    @Requires(property = "spec.name", value = "ServletFilterTest")
    static class Filters {

        @Bean
        @Named("first")
        VaadinServletFilter first() {
            return new HeaderFilter("X-First", "first");
        }

        @Bean
        @Named("second")
        VaadinServletFilter second() {
            return new HeaderFilter("X-Second", "second");
        }
    }

    record HeaderFilter(String name, String value) implements VaadinServletFilter {
        @Override
        public void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
            response.setHeader(name, value);
            chain.doFilter(request, response);
        }
    }
}
