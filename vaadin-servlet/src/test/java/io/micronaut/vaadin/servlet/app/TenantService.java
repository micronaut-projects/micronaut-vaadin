package io.micronaut.vaadin.servlet.app;

import io.micronaut.context.annotation.Executable;
import jakarta.inject.Singleton;

@Singleton
public class TenantService {

    @Executable
    public String tenant() {
        return "Tenant from Micronaut";
    }

    @Executable
    public String report(String id) {
        return "Report " + id + " from Micronaut";
    }
}
