package io.micronaut.vaadin.security;

import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.security.rules.ConfigurationInterceptUrlMapRule;
import io.micronaut.security.rules.SecurityRuleResult;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.web.router.RouteAttributes;
import io.micronaut.web.router.RouteMatch;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaadinSecurityRuleTest {

    private static final RouteMatch<?> VAADIN_ROUTE = routeMatch();
    private static final RouteMatch<?> APPLICATION_ROUTE = routeMatch();
    private static final VaadinRoutes VAADIN_ROUTES = match -> match == VAADIN_ROUTE;

    @Test
    void allowsVaadinStaticAssetsAndPushAheadOfInterceptUrlMap() {
        VaadinConfigurationProperties vaadinConfig = new VaadinConfigurationProperties();
        VaadinSecurityRule rule = new VaadinSecurityRule(vaadinConfig, null, VAADIN_ROUTES);

        assertTrue(rule.getOrder() < ConfigurationInterceptUrlMapRule.ORDER);
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/static/foo.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/build/bundle.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/themes/mytheme/styles.css"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, HttpMethod.HEAD, "/VAADIN/static/foo.js", VAADIN_ROUTE));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/push"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, HttpMethod.POST, "/VAADIN/push", VAADIN_ROUTE));

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/admin"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/api/secret?v-r=uidl"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/VAADIN/dynamic/resource/123"));
    }

    @Test
    void leavesStaticAssetPathsToTheOtherRulesForOtherMethods() {
        VaadinSecurityRule rule = new VaadinSecurityRule(new VaadinConfigurationProperties(), null, VAADIN_ROUTES);

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.POST, "/VAADIN/static/foo.js", VAADIN_ROUTE));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.PUT, "/VAADIN/build/bundle.js", VAADIN_ROUTE));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.DELETE, "/VAADIN/themes/mytheme/styles.css", VAADIN_ROUTE));
    }

    @Test
    void leavesTheRoutesOfTheApplicationToTheOtherRules() {
        VaadinSecurityRule rule = new VaadinSecurityRule(new VaadinConfigurationProperties(), null, VAADIN_ROUTES);

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.GET, "/VAADIN/static/report", APPLICATION_ROUTE));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.GET, "/VAADIN/build/report", APPLICATION_ROUTE));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.GET, "/VAADIN/themes/report", APPLICATION_ROUTE));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.GET, "/VAADIN/push", APPLICATION_ROUTE));
        // a request without a matched route
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, HttpMethod.GET, "/VAADIN/static/foo.js", null));
    }

    @Test
    void allowsNothingWithoutVaadinRoutes() {
        // on a servlet container, Vaadin's requests are not Micronaut routes
        VaadinSecurityRule rule = new VaadinSecurityRule(new VaadinConfigurationProperties(), null, null);

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/VAADIN/static/foo.js"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/VAADIN/push"));
    }

    @Test
    void respectsCustomUrlMappingAndContextPath() {
        VaadinConfigurationProperties vaadinConfig = new VaadinConfigurationProperties();
        vaadinConfig.setUrlMapping("/ui/*");
        HttpServerConfiguration serverConfig = new HttpServerConfiguration();
        serverConfig.setContextPath("/app");
        VaadinSecurityRule rule = new VaadinSecurityRule(vaadinConfig, serverConfig, VAADIN_ROUTES);

        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/VAADIN/static/foo.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/VAADIN/push"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/ui/VAADIN/push"));

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/app/ui/admin"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/app/VAADIN/dynamic/resource/123"));
    }

    @Test
    void leavesARuleCheckWithoutARequestToTheOtherRules() {
        VaadinSecurityRule rule = new VaadinSecurityRule(new VaadinConfigurationProperties(), null, VAADIN_ROUTES);

        assertEquals(SecurityRuleResult.UNKNOWN, Mono.from(rule.check(null, null)).block());
    }

    private static SecurityRuleResult check(VaadinSecurityRule rule, String uri) {
        return check(rule, HttpMethod.GET, uri, VAADIN_ROUTE);
    }

    private static SecurityRuleResult check(VaadinSecurityRule rule, HttpMethod method, String uri, RouteMatch<?> routeMatch) {
        MutableHttpRequest<Object> request = HttpRequest.create(method, uri);
        if (routeMatch != null) {
            RouteAttributes.setRouteMatch(request, routeMatch);
        }
        return Mono.from(rule.check(request, null)).block();
    }

    /**
     * A route match that is only compared by identity.
     */
    private static RouteMatch<?> routeMatch() {
        return (RouteMatch<?>) Proxy.newProxyInstance(RouteMatch.class.getClassLoader(), new Class<?>[] {RouteMatch.class}, (proxy, method, args) -> switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "RouteMatch@" + System.identityHashCode(proxy);
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }
}
