package io.micronaut.vaadin.netty;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A spooled body without POSIX permissions is restricted to its owner, whatever the others could do before.
 */
class SpooledBodyPermissionsTest {

    @TempDir
    Path tempDir;

    @Test
    void thePermissionsOfTheOthersAreTakenAway() throws IOException {
        // the permissions are read back as POSIX ones
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        Path file = Files.createFile(tempDir.resolve("body.tmp"));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxrwxrwx"));

        SpooledBody.restrictToOwner(file.toFile());

        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
    }
}
