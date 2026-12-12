package io.micronaut.vaadin.netty;

import io.micronaut.context.annotation.Property;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A multipart request reaches Vaadin with its parts read into temporary files, which are deleted once
 * Vaadin has served it. The browser tests upload through Vaadin's upload component.
 */
@MicronautTest
@Property(name = "spec.name", value = "UploadTest")
@Property(name = "vaadin.production-mode", value = "true")
class UploadTest {

    private static final String BOUNDARY = "boundary";

    @Inject
    EmbeddedServer server;

    @Test
    void vaadinReadsTheFilesAndFieldsOfAForm() throws Exception {
        String body = """
            --boundary\r
            Content-Disposition: form-data; name="file"; filename="hello.txt"\r
            Content-Type: text/plain\r
            X-Tag: one\r
            X-Tag: two\r
            \r
            Hello\r
            --boundary\r
            Content-Disposition: form-data; name="name"\r
            \r
            value\r
            --boundary\r
            Content-Disposition: form-data; name="name"\r
            \r
            other\r
            --boundary--\r
            """;
        HttpResponse<String> response = post("/upload-echo?name=query", "multipart/form-data; boundary=" + BOUNDARY, body);
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("""
            hello.txt=Hello x-tag=[one, two]
            name=[query, value, other]
            """, response.body());
    }

    @Test
    void anotherMultipartBodyReachesVaadinAsItWasSent() throws Exception {
        String body = """
            --boundary\r
            Content-Type: text/plain\r
            \r
            Hello\r
            --boundary--\r
            """;
        HttpResponse<String> response = post("/upload-echo", "multipart/mixed; boundary=" + BOUNDARY, body);
        assertEquals(200, response.statusCode(), response::body);
        assertEquals("raw=" + body, response.body());
    }

    private HttpResponse<String> post(String path, String contentType, String body) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(server.getURI().resolve(path))
                    .header("Content-Type", contentType)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
        }
    }
}
