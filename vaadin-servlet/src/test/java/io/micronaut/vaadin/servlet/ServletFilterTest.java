package io.micronaut.vaadin.servlet;

import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.annotation.Order;
import io.micronaut.core.order.Ordered;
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
import java.util.List;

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

    @Test
    void filtersRunInTheOrderOfTheirBeans() {
        // the @Order of a bean definition ranks with the order of an Ordered bean: the filter of order -10 runs first
        HttpResponse<String> response = client.toBlocking().exchange("/", String.class);
        assertEquals(List.of("annotated", "ordered"), response.getHeaders().getAll("X-Order"));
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

        @Bean
        @Named("ordered")
        VaadinServletFilter ordered() {
            return new OrderedFilter("ordered", 0);
        }

        @Bean
        @Named("annotated")
        @Order(-10)
        VaadinServletFilter annotated() {
            return new OrderFilter("annotated");
        }
    }

    record HeaderFilter(String name, String value) implements VaadinServletFilter {
        @Override
        public void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
            response.setHeader(name, value);
            chain.doFilter(request, response);
        }
    }

    record OrderFilter(String name) implements VaadinServletFilter {
        @Override
        public void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
            response.addHeader("X-Order", name);
            chain.doFilter(request, response);
        }
    }

    record OrderedFilter(String name, int order) implements VaadinServletFilter, Ordered {
        @Override
        public void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
            response.addHeader("X-Order", name);
            chain.doFilter(request, response);
        }

        @Override
        public int getOrder() {
            return order;
        }
    }
}
