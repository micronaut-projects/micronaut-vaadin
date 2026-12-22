/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.vaadin.netty;

import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The body of a response, kept in memory while it is small, and spooled to a temporary file once it grows past a
 * threshold, as a download or a large static file does: the heap holds at most the threshold, however large the body.
 * The file is deleted once the body is sent, or reset.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class SpooledBody extends OutputStream {

    /**
     * The size up to which a body stays in memory.
     */
    static final int DEFAULT_THRESHOLD = 256 * 1024;

    private static final String PREFIX = "micronaut-vaadin-response-";
    // the POSIX permissions of a spooled file: its owner reads and writes it, and nobody else
    private static final Set<PosixFilePermission> OWNER_POSIX_PERMISSIONS =
        Collections.unmodifiableSet(PosixFilePermissions.fromString("rw-------"));
    // what the owner of a spooled file may do with it, on a file system with access control lists
    private static final Set<AclEntryPermission> OWNER_PERMISSIONS = Collections.unmodifiableSet(EnumSet.of(
        AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA,
        AclEntryPermission.READ_ATTRIBUTES, AclEntryPermission.WRITE_ATTRIBUTES, AclEntryPermission.READ_NAMED_ATTRS,
        AclEntryPermission.WRITE_NAMED_ATTRS, AclEntryPermission.READ_ACL, AclEntryPermission.WRITE_ACL,
        AclEntryPermission.DELETE, AclEntryPermission.SYNCHRONIZE));

    private final int threshold;
    private final ByteArrayOutputStream memory = new ByteArrayOutputStream();
    private @Nullable Path file;
    private @Nullable OutputStream fileOut;
    private long size;

    SpooledBody() {
        this(DEFAULT_THRESHOLD);
    }

    SpooledBody(int threshold) {
        this.threshold = threshold;
    }

    @Override
    public void write(int b) throws IOException {
        target(1).write(b);
        size++;
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
        target(length).write(bytes, offset, length);
        size += length;
    }

    @Override
    public void flush() throws IOException {
        if (fileOut != null) {
            fileOut.flush();
        }
    }

    /**
     * @return The number of bytes written
     */
    long size() {
        return size;
    }

    /**
     * @return Whether the body was spooled to a file
     */
    boolean isSpooled() {
        return file != null;
    }

    /**
     * @return The file the body was spooled to, if any
     */
    @Nullable Path file() {
        return file;
    }

    /**
     * @return The body, when it is in memory
     */
    byte[] toByteArray() {
        if (file != null) {
            throw new IllegalStateException("The body was spooled to a file");
        }
        return memory.toByteArray();
    }

    /**
     * Hands the body over to whoever sends it: the stream deletes the file of a spooled body when it is closed.
     *
     * @return A stream of the body
     */
    InputStream toInputStream() {
        if (file == null) {
            return new ByteArrayInputStream(memory.toByteArray());
        }
        try {
            OutputStream out = fileOut;
            if (out != null) {
                out.close();
            }
            InputStream in = Files.newInputStream(file, StandardOpenOption.DELETE_ON_CLOSE);
            file = null;
            fileOut = null;
            return in;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the spooled body of a response", e);
        }
    }

    /**
     * Discards what was written.
     */
    void reset() {
        memory.reset();
        discardFile();
        size = 0;
    }

    /**
     * Deletes the file of a body that is not sent.
     */
    void discard() {
        discardFile();
    }

    private OutputStream target(int length) throws IOException {
        if (fileOut != null) {
            return fileOut;
        }
        if (memory.size() + (long) length <= threshold) {
            return memory;
        }
        Path spool = createFile();
        OutputStream out = open(spool, created -> Files.newOutputStream(created, StandardOpenOption.WRITE));
        file = spool;
        fileOut = out;
        memory.writeTo(out);
        memory.reset();
        return out;
    }

    /**
     * Opens a spooled file that was just created, deleting it when it cannot be opened: the body has no file yet, so
     * discarding the body would not find this one.
     *
     * @param spool  The file
     * @param opener Opens it
     * @return The stream that writes the file
     * @throws IOException When the file cannot be opened, the failure of the opener, with that of the deletion suppressed
     */
    static OutputStream open(Path spool, Opener opener) throws IOException {
        try {
            return opener.open(spool);
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(spool);
            } catch (IOException | RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private void discardFile() {
        OutputStream out = fileOut;
        Path spool = file;
        file = null;
        fileOut = null;
        try {
            delete(out, spool);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete the spooled body of a response", e);
        }
    }

    /**
     * Closes the stream of a spooled file and deletes the file, even when the stream cannot be closed.
     *
     * @param out   The stream that writes the file, if it is open
     * @param spool The file, if there is one
     * @throws IOException The first failure, with the one of the deletion suppressed when both fail
     */
    static void delete(@Nullable OutputStream out, @Nullable Path spool) throws IOException {
        IOException failure = null;
        if (out != null) {
            try {
                out.close();
            } catch (IOException e) {
                failure = e;
            }
        }
        if (spool != null) {
            try {
                Files.deleteIfExists(spool);
            } catch (IOException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static Path createFile() throws IOException {
        return createFile(Path.of(System.getProperty("java.io.tmpdir")));
    }

    /**
     * Creates the file of a body in a directory that others may share, such as the temporary directory, readable
     * and writable by the user running the application alone: with POSIX permissions, or with an access control list
     * that grants only the owner, as on Windows. What counts is what the volume of the directory enforces, which may
     * be less than its file system supports, so the file is read back once restricted: a volume that does not keep
     * the body from the others gets no file, and the body is not spooled.
     *
     * @param directory The directory of the file
     * @return The file
     * @throws IOException When the file cannot be created, or restricted to its owner
     */
    static Path createFile(Path directory) throws IOException {
        return createFile(directory, Permissions.OF_VOLUME);
    }

    /**
     * @param directory   The directory of the file
     * @param permissions Reads back the permissions the volume keeps
     * @return The file
     * @throws IOException When the file cannot be created, or restricted to its owner
     */
    static Path createFile(Path directory, Permissions permissions) throws IOException {
        FileStore volume = Files.getFileStore(directory);
        boolean posix = volume.supportsFileAttributeView(PosixFileAttributeView.class);
        if (!posix && !volume.supportsFileAttributeView(AclFileAttributeView.class)) {
            throw new IOException("Cannot restrict the spooled body of a response to the user running the application: "
                + "the volume of " + directory + " has neither POSIX permissions nor access control lists");
        }
        // the file is restricted while it is still empty, or deleted
        Path spooled = posix
            ? Files.createTempFile(directory, PREFIX, ".tmp", PosixFilePermissions.asFileAttribute(OWNER_POSIX_PERMISSIONS))
            : Files.createTempFile(directory, PREFIX, ".tmp"); // NOSONAR
        try {
            if (posix) {
                Files.setPosixFilePermissions(spooled, OWNER_POSIX_PERMISSIONS);
                if (!OWNER_POSIX_PERMISSIONS.equals(permissions.posix(spooled))) {
                    throw new IOException("The volume does not keep the POSIX permissions of the file");
                }
            } else {
                restrictAcl(spooled, permissions);
            }
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(spooled);
            throw new IOException("Cannot restrict the spooled body of a response to the user running the application", e);
        }
        return spooled;
    }

    private static void restrictAcl(Path file, Permissions permissions) throws IOException {
        AclFileAttributeView acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl == null) {
            throw new IOException("The file has no access control list");
        }
        UserPrincipal owner = acl.getOwner();
        acl.setAcl(List.of(AclEntry.newBuilder()
            .setType(AclEntryType.ALLOW)
            .setPrincipal(owner)
            .setPermissions(OWNER_PERMISSIONS)
            .build()));
        // the volume may store the permissions in its own form: what counts is that it grants nobody but the owner
        List<AclEntry> kept = permissions.acl(acl);
        boolean ownerOnly = !kept.isEmpty() && kept.stream()
            .allMatch(entry -> entry.type() == AclEntryType.ALLOW && owner.equals(entry.principal()));
        boolean ownerAccess = kept.stream().anyMatch(entry -> entry.permissions()
            .containsAll(Set.of(AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA)));
        if (!ownerOnly || !ownerAccess) {
            throw new IOException("The volume does not keep the access control list of the file");
        }
    }

    /**
     * Opens the stream that writes a spooled file.
     */
    @FunctionalInterface
    interface Opener {

        /**
         * @param spool The file
         * @return The stream that writes it
         * @throws IOException When it cannot be opened
         */
        OutputStream open(Path spool) throws IOException;
    }

    /**
     * Reads the permissions that the volume of a spooled file keeps for it.
     */
    interface Permissions {

        /**
         * The permissions as the volume keeps them.
         */
        Permissions OF_VOLUME = new Permissions() {
            @Override
            public Set<PosixFilePermission> posix(Path file) throws IOException {
                return Files.getPosixFilePermissions(file);
            }

            @Override
            public List<AclEntry> acl(AclFileAttributeView view) throws IOException {
                return view.getAcl();
            }
        };

        /**
         * @param file The file
         * @return Its POSIX permissions
         * @throws IOException When they cannot be read
         */
        Set<PosixFilePermission> posix(Path file) throws IOException;

        /**
         * @param view The access control list of a file
         * @return Its entries
         * @throws IOException When they cannot be read
         */
        List<AclEntry> acl(AclFileAttributeView view) throws IOException;
    }
}
