package io.micronaut.vaadin.netty;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    void aVolumeThatLoosensThePosixPermissionsGetsNoFile() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic", "owner", "posix")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));
            SpooledBody.Permissions loosened = new SpooledBody.Permissions() {
                @Override
                public Set<PosixFilePermission> posix(Path file) {
                    return PosixFilePermissions.fromString("rw-r--r--");
                }

                @Override
                public List<AclEntry> acl(AclFileAttributeView view) throws IOException {
                    return view.getAcl();
                }
            };

            assertThrows(IOException.class, () -> SpooledBody.createFile(directory, loosened));

            assertEmpty(directory);
        }
    }

    @Test
    void aVolumeThatGrantsAnotherUserGetsNoFile() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.windows().toBuilder()
            .setAttributeViews("basic", "owner", "acl")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("C:\\temp"));
            UserPrincipal other = fileSystem.getUserPrincipalLookupService().lookupPrincipalByName("other");
            SpooledBody.Permissions widened = new SpooledBody.Permissions() {
                @Override
                public Set<PosixFilePermission> posix(Path file) throws IOException {
                    return Files.getPosixFilePermissions(file);
                }

                @Override
                public List<AclEntry> acl(AclFileAttributeView view) throws IOException {
                    List<AclEntry> kept = new ArrayList<>(view.getAcl());
                    kept.add(AclEntry.newBuilder()
                        .setType(AclEntryType.ALLOW)
                        .setPrincipal(other)
                        .setPermissions(AclEntryPermission.READ_DATA)
                        .build());
                    return kept;
                }
            };

            assertThrows(IOException.class, () -> SpooledBody.createFile(directory, widened));

            assertEmpty(directory);
        }
    }

    @Test
    void onAFileSystemWithNeitherNoFileIsCreated() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));

            assertThrows(IOException.class, () -> SpooledBody.createFile(directory));

            assertEmpty(directory);
        }
    }

    @Test
    void aFileThatCannotBeOpenedIsDeletedAndTheFailureReachesTheCaller() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic", "owner", "posix")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));
            Path spool = SpooledBody.createFile(directory);
            IOException failure = new IOException("the stream cannot be opened");

            IOException thrown = assertThrows(IOException.class, () -> SpooledBody.open(spool, created -> {
                throw failure;
            }));

            assertSame(failure, thrown);
            assertEmpty(directory);
        }
    }

    @Test
    void aFileWhoseStreamCannotBeClosedIsStillDeleted() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix().toBuilder()
            .setAttributeViews("basic", "owner", "posix")
            .build())) {
            Path directory = Files.createDirectories(fileSystem.getPath("/tmp"));
            Path spool = SpooledBody.createFile(directory);
            IOException failure = new IOException("the stream cannot be closed");
            OutputStream out = new OutputStream() {
                @Override
                public void write(int b) {
                    // nothing is written
                }

                @Override
                public void close() throws IOException {
                    throw failure;
                }
            };

            IOException thrown = assertThrows(IOException.class, () -> SpooledBody.delete(out, spool));

            assertSame(failure, thrown);
            assertEmpty(directory);
        }
    }

    private static void assertEmpty(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            assertFalse(files.findAny().isPresent(), "the spooled file that failed is deleted");
        }
    }
}
