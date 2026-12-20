package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.web.router.Router;
import io.micronaut.web.router.UriRouteMatch;
import io.micronaut.vaadin.netty.app.ApiController;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The routes of Vaadin are told from those of the application.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
class VaadinNettyRouteTest {

    @Inject
    Router router;

    @Test
    void vaadinRoutesAreVaadinRoutes() {
        assertTrue(matches(HttpMethod.GET, "/VAADIN/static/push/vaadinPush.js").stream().allMatch(VaadinNettyRoute::isVaadinRoute));
        assertTrue(matches(HttpMethod.POST, "/VAADIN/push").stream().allMatch(VaadinNettyRoute::isVaadinRoute));
        // the push WebSocket endpoint and Vaadin's route for its long polling
        List<UriRouteMatch<Object, Object>> push = matches(HttpMethod.GET, "/VAADIN/push");
        assertTrue(push.size() > 1, push::toString);
        assertTrue(push.stream().allMatch(VaadinNettyRoute::isVaadinRoute), push::toString);
    }

    @Test
    void controllersAreNotVaadinRoutes() {
        List<UriRouteMatch<Object, Object>> controller = matches(HttpMethod.GET, "/api/hello").stream()
            .filter(match -> match.getRouteInfo().getDeclaringType() == ApiController.class)
            .toList();
        assertFalse(controller.isEmpty());
        assertFalse(controller.stream().anyMatch(VaadinNettyRoute::isVaadinRoute));
    }

    private List<UriRouteMatch<Object, Object>> matches(HttpMethod method, String path) {
        List<UriRouteMatch<Object, Object>> matches = router.<Object, Object>find(method, path, HttpRequest.create(method, path)).toList();
        assertFalse(matches.isEmpty(), path);
        return matches;
    }
}
