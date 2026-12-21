package io.micronaut.vaadin.servlet.app;

import io.micronaut.context.ExecutionHandleLocator;
import io.micronaut.web.router.DefaultRouteBuilder;
import jakarta.inject.Singleton;

/**
 * Routes with conditions on the request: {@code /tenant} is served only to the requests of a tenant, those that
 * carry an {@code X-Tenant} header, and {@code /reports/{id}} only to requests whose path is under {@code /reports/}.
 */
@Singleton
public class TenantRoutes extends DefaultRouteBuilder {

    public TenantRoutes(ExecutionHandleLocator locator, UriNamingStrategy naming, TenantService tenants) {
        super(locator, naming);
        GET("/tenant", tenants, "tenant").where(request -> request.getHeaders().contains("X-Tenant"));
        GET("/reports/{id}", tenants, "report", String.class).where(request -> request.getPath().startsWith("/reports/"));
    }
}
