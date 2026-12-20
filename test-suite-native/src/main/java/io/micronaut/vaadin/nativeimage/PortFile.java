package io.micronaut.vaadin.nativeimage;

import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.runtime.server.event.ServerStartupEvent;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Writes the port the server bound to a file, for the browser tests: they start the executable on a random port,
 * so that no other process can take the port between choosing it and binding it.
 */
@Singleton
@Requires(property = PortFile.PROPERTY)
final class PortFile implements ApplicationEventListener<ServerStartupEvent> {

    static final String PROPERTY = "test.port-file";

    private final Path file;

    PortFile(@Property(name = PROPERTY) String file) {
        this.file = Path.of(file);
    }

    @Override
    public void onApplicationEvent(ServerStartupEvent event) {
        try {
            // written whole, then moved into place, so that the tests never read a part of it
            Path written = Files.writeString(file.resolveSibling(file.getFileName() + ".tmp"),
                String.valueOf(event.getSource().getPort()), StandardCharsets.US_ASCII);
            Files.move(written, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
