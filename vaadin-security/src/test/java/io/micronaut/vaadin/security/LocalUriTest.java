package io.micronaut.vaadin.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocalUriTest {

    @Test
    void keepsThePathAndQuery() {
        assertEquals("/profile", LocalUri.of("", "/profile", null, null));
        assertEquals("/search?q=a%20b", LocalUri.of("", "/search", null, "q=a%20b"));
        assertEquals("/app/ui/admin", LocalUri.of("/app", "/ui", "/admin", null));
        assertEquals("/", LocalUri.of("", "", null, null));
        assertEquals("/", LocalUri.of(null, null, null, null));
    }

    @Test
    void encodesTheDecodedPath() {
        assertEquals("/caf%C3%A9", LocalUri.of("", "/café", null, null));
        assertEquals("/a%20b", LocalUri.of("", "/a b", null, null));
        assertEquals("/50%25", LocalUri.of("", "/50%", null, null));
        assertEquals("/a%3Bb", LocalUri.of("", "/a;b", null, null));
        assertEquals("/a%3Fb%23c", LocalUri.of("", "/a?b#c", null, null));
        assertEquals("/a%5Cb", LocalUri.of("", "/a\\b", null, null));
    }

    @Test
    void keepsTheEncodedContextPathAsItIs() {
        // the container gives the context path encoded, and the servlet path and path info decoded
        assertEquals("/my%20app/ui/admin", LocalUri.of("/my%20app", "/ui", "/admin", null));
        assertEquals("/my%20app/a%20b", LocalUri.of("/my%20app", "/a b", null, null));
        assertEquals("/my%20app", LocalUri.of("/my%20app", "", null, null));
        assertEquals("/", LocalUri.of("/my app", "/ui", null, null));
        assertEquals("/", LocalUri.of("//other.example", "/ui", null, null));
        assertEquals("/", LocalUri.of("/a/..", "/ui", null, null));
    }

    @Test
    void usesTheMappedPartsRatherThanTheRequestUri() {
        // a container gives the parts without the parameters of the segments, decoded and normalized
        assertEquals("/admin", LocalUri.of("", "", "/admin", null));
        assertEquals("/ui/admin", LocalUri.of("", "/ui", "/admin", null));
    }

    @Test
    void fallsBackToTheRootForAnythingButAPlainAbsolutePath() {
        assertEquals("/", LocalUri.of("", "//other.example/x", null, null));
        assertEquals("/", LocalUri.of("", "relative", null, null));
        assertEquals("/", LocalUri.of("", "/a/../admin", null, null));
        assertEquals("/", LocalUri.of("", "/a/./admin", null, null));
        assertEquals("/", LocalUri.of("", "/..", null, null));
        assertEquals("/profile", LocalUri.of("", "/profile", null, "q={bad}"));
    }
}
