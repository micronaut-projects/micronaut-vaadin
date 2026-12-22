package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Downloads whose names Vaadin encodes in their URLs.
 */
@Route("downloads")
public class DownloadView extends Div {

    public static final List<String> NAMES = List.of("plain.txt", "my report.txt", "Jörg+1.txt");

    public DownloadView() {
        for (String name : NAMES) {
            byte[] content = ("content of " + name).getBytes(StandardCharsets.UTF_8);
            add(new Anchor(DownloadHandler.fromInputStream(event ->
                new DownloadResponse(new ByteArrayInputStream(content), name, "text/plain", content.length), name), name));
        }
    }
}
