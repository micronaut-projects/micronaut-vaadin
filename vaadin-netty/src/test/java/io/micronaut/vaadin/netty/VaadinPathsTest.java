package io.micronaut.vaadin.netty;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The paths of requests, split and decoded as a servlet container does.
 */
class VaadinPathsTest {

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        // context path, mapping, path, servlet path, path info
        "null, /*, /, '', /",
        "null, /*, /orders/1, '', /orders/1",
        "/, /*, /orders/1, '', /orders/1",
        "/app, /*, /app, '', /",
        "/app, /*, /app/orders, '', /orders",
        "app/, /*, /app/orders, '', /orders",
        "/app, /*, /application, '', /application",
        "null, /ui/*, /ui, /ui, null",
        "null, /ui/*, /ui/orders, /ui, /orders",
        "/app, /ui/*, /app/ui/orders, /ui, /orders",
        "null, /ui/*, /VAADIN/build/a.js, /VAADIN, /build/a.js",
        "null, /ui/*, /ui/J%C3%B6rg%20B, /ui, /Jörg B"
    })
    void splitsAPath(String contextPath, String mapping, String path, String servletPath, String pathInfo) {
        assertEquals(new VaadinPaths.ServletPath(servletPath, pathInfo), new VaadinPaths(contextPath, mapping).split(path));
    }

    @ParameterizedTest
    @CsvSource({
        "/my%20report.txt, /my report.txt",
        "/J%C3%B6rg, /Jörg",
        "/%f0%9f%98%80, /😀",
        // a plus sign is not a space in a path, and the decoded text is not decoded again
        "/a+b, /a+b",
        "/a%2Bb, /a+b",
        "/100%25, /100%",
        "/%2541, /%41",
        "/a..b, /a..b",
        "/.well-known, /.well-known"
    })
    void decodesAPath(String encoded, String decoded) {
        assertEquals(decoded, VaadinPaths.decode(encoded));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/a%2Fb", "/a%2fb", "/a%5Cb",
        "/../a", "/a/..", "/./a", "/%2e%2e/a", "/%2E./a", "/a/%2e",
        "/a%00", "/a%0a", "/a%7F",
        "/a%", "/a%2", "/a%zz", "/a%C3", "/%C0%AEa"
    })
    void refusesAMalformedOrAmbiguousPath(String path) {
        assertThrows(IllegalArgumentException.class, () -> VaadinPaths.decode(path));
    }

    @Test
    void thePathOfAnExclusionIsDecodedWhenItCanBe() {
        VaadinPaths paths = new VaadinPaths("/app", "/*");
        assertEquals("/daily reports/today", paths.decodedRelative("/app/daily%20reports/today"));
        assertEquals("/daily%20reports/a%2Fb", paths.decodedRelative("/app/daily%20reports/a%2Fb"));
    }

    @Test
    void findsThePushPath() {
        VaadinPaths paths = new VaadinPaths("/app", "/ui/*");
        assertTrue(paths.isPushPath("/app/ui/VAADIN/push"));
        assertFalse(paths.isPushPath("/app/VAADIN/push"));
        assertFalse(paths.isPushPath("/app/ui/VAADIN/push/"));
        assertTrue(new VaadinPaths(null, "/*").isPushPath("/VAADIN/push"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ui/*", "/ui", "*.html"})
    void refusesAMappingThatIsNotAPrefix(String mapping) {
        assertThrows(IllegalArgumentException.class, () -> new VaadinPaths(null, mapping));
    }
}
