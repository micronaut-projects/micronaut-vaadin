package io.micronaut.vaadin.netty.app;

import io.micronaut.context.annotation.Requires;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;

/**
 * A controller below the prefix of Vaadin, which takes precedence over Vaadin.
 */
@Requires(property = "spec.name", value = "PrefixMappingTest")
@Controller("/ui/status")
public class PrefixOverlapController {

    @Get
    public String status() {
        return "Served by a controller";
    }
}
