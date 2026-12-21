package io.micronaut.vaadin.netty;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The file of a spooled body is readable and writable by the user running the application alone, whatever the file
 * system, or it is not created.
 */
class SpooledBodyPermissionsTest {

    @Test
    void onAFileSystemWithAccessControlListsOnlyTheOwnerIsGranted() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.windows().toBuilder()
            .setAttributeViews("basic", "owner", "acl")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("C:\\temp"));

            Path file = SpooledBody.createFile(directory);

            AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class);
            List<AclEntry> acl = view.getAcl();
            assertEquals(1, acl.size(), "the entries of everyone but the owner are gone");
            AclEntry entry = acl.get(0);
            assertEquals(AclEntryType.ALLOW, entry.type());
            assertEquals(view.getOwner(), entry.principal());
            assertTrue(entry.permissions().containsAll(Set.of(AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA)));
        }
    }

    @Test
    void onAFileSystemWithPosixPermissionsOnlyTheOwnerMayReadAndWrite() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic", "owner", "posix")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));

            Path file = SpooledBody.createFile(directory);

            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        }
    }

    @Test
    void onAFileSystemWithNeitherNoFileIsCreated() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));

            assertThrows(IOException.class, () -> SpooledBody.createFile(directory));

            try (var files = Files.list(directory)) {
                assertFalse(files.findAny().isPresent());
            }
        }
    }
}
