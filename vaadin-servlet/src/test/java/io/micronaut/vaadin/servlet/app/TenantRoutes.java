package io.micronaut.vaadin.servlet.app;

import io.micronaut.context.ExecutionHandleLocator;
import io.micronaut.web.router.DefaultRouteBuilder;
import jakarta.inject.Singleton;

/**
 * A route that Micronaut serves only to the requests of a tenant: those that carry an {@code X-Tenant} header.
 */
@Singleton
public class TenantRoutes extends DefaultRouteBuilder {

    public TenantRoutes(ExecutionHandleLocator locator, UriNamingStrategy naming, TenantService tenants) {
        super(locator, naming);
        GET("/tenant", tenants, "tenant").where(request -> request.getHeaders().contains("X-Tenant"));
    }
}
