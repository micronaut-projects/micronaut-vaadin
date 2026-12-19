package io.micronaut.vaadin.security;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.security.rules.ConfigurationInterceptUrlMapRule;
import io.micronaut.security.rules.SecurityRuleResult;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaadinSecurityRuleTest {

    @Test
    void allowsVaadinStaticAssetsAndPushAheadOfInterceptUrlMap() {
        VaadinConfigurationProperties vaadinConfig = new VaadinConfigurationProperties();
        VaadinSecurityRule rule = new VaadinSecurityRule(vaadinConfig, null);

        assertTrue(rule.getOrder() < ConfigurationInterceptUrlMapRule.ORDER);
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/static/foo.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/build/bundle.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/themes/mytheme/styles.css"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/VAADIN/push"));

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/admin"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/api/secret?v-r=uidl"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/VAADIN/dynamic/resource/123"));
    }

    @Test
    void respectsCustomUrlMappingAndContextPath() {
        VaadinConfigurationProperties vaadinConfig = new VaadinConfigurationProperties();
        vaadinConfig.setUrlMapping("/ui/*");
        HttpServerConfiguration serverConfig = new HttpServerConfiguration();
        serverConfig.setContextPath("/app");
        VaadinSecurityRule rule = new VaadinSecurityRule(vaadinConfig, serverConfig);

        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/VAADIN/static/foo.js"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/VAADIN/push"));
        assertEquals(SecurityRuleResult.ALLOWED, check(rule, "/app/ui/VAADIN/push"));

        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/app/ui/admin"));
        assertEquals(SecurityRuleResult.UNKNOWN, check(rule, "/app/VAADIN/dynamic/resource/123"));
    }

    private static SecurityRuleResult check(VaadinSecurityRule rule, String uri) {
        return Mono.from(rule.check(HttpRequest.GET(uri), null)).block();
    }
}
