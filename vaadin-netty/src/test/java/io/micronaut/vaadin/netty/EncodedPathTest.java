package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.vaadin.netty.app.DownloadView;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Requests whose paths have encoded characters.
 */
@MicronautTest
@Property(name = "vaadin.production-mode", value = "true")
@Property(name = "vaadin.eager-server-load", value = "true")
@Property(name = "vaadin.exclude-urls", value = "/parameter/daily reports,/parameter/excluded/**")
class EncodedPathTest {

    private static final Pattern DOWNLOAD = Pattern.compile("VAADIN/dynamic/resource/[^\"\\\\]+");

    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @Inject
    EmbeddedServer server;

    @AfterEach
    void close() {
        client.shutdownNow();
    }

    @Test
    void downloadsAreServedWhateverTheirNames() throws Exception {
        Set<String> urls = new HashSet<>();
        Matcher matcher = DOWNLOAD.matcher(get("/downloads").body());
        while (matcher.find()) {
            urls.add(matcher.group());
        }
        Set<String> contents = new HashSet<>();
        for (String url : urls) {
            HttpResponse<String> response = get("/" + url);
            assertEquals(200, response.statusCode(), url);
            contents.add(response.body());
        }
        assertEquals(DownloadView.NAMES.stream().map("content of "::concat).collect(Collectors.toSet()), contents, urls::toString);
    }

    @Test
    void theParameterOfARouteIsDecoded() throws Exception {
        String body = get("/parameter/J%C3%B6rg%20B+C").body();
        assertTrue(body.contains("Parameter: Jörg B+C"), body);
    }

    @Test
    void aResourceWithASpaceInItsNameIsServed() throws Exception {
        assertEquals("with a space\n", get("/files/with%20space.txt").body());
    }

    @Test
    void anExclusionMatchesTheDecodedPath() throws Exception {
        // the view would show this one, as it shows any other: Micronaut answers instead, and has no such route
        assertEquals(404, get("/parameter/daily%20reports").statusCode());
        // a path that Vaadin would refuse can be excluded too
        assertEquals(404, get("/parameter/excluded/a%2Fb").statusCode());
        assertEquals(200, get("/parameter/daily%20report").statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/parameter/a%2Fb", "/files/%2e%2e/files/with%20space.txt", "/parameter/a%00"})
    void anAmbiguousPathIsABadRequest(String path) throws Exception {
        assertEquals(400, get(path).statusCode());
    }

    private HttpResponse<String> get(String path) throws Exception {
        URI uri = URI.create("http://localhost:" + server.getPort() + path);
        return client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
    }
}
