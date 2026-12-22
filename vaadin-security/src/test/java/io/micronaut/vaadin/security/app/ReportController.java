package io.micronaut.vaadin.security.app;

import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;

/**
 * A controller of the application below the path of Vaadin's static resources, with no access rule of its own.
 */
@Controller("/VAADIN/static/reports")
public class ReportController {

    @Get("/daily")
    public String daily() {
        return "daily report";
    }
}
