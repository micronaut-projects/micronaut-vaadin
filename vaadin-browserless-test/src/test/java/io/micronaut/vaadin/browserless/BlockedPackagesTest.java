package io.micronaut.vaadin.browserless;

import io.micronaut.context.annotation.Property;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.browserless.app.HelloView;
import io.micronaut.vaadin.browserless.app.hidden.HiddenView;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The routes of a browserless test follow {@code vaadin.blocked-packages}, as those of the application do.
 */
@MicronautTest
@Property(name = "vaadin.blocked-packages", value = "io.micronaut.vaadin.browserless.app.hidden")
class BlockedPackagesTest extends MicronautBrowserlessTest {

    @Test
    void theViewsOfABlockedPackageAreNotRoutes() {
        Set<?> routes = discoverRoutes().getRoutes();
        assertTrue(routes.contains(HelloView.class), routes::toString);
        assertFalse(routes.contains(HiddenView.class), routes::toString);
    }
}
