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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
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
        OutputStream out = Files.newOutputStream(spool, StandardOpenOption.WRITE);
        file = spool;
        fileOut = out;
        memory.writeTo(out);
        memory.reset();
        return out;
    }

    private void discardFile() {
        try {
            if (fileOut != null) {
                fileOut.close();
            }
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete the spooled body of a response", e);
        } finally {
            file = null;
            fileOut = null;
        }
    }

    private static Path createFile() throws IOException {
        return createFile(Path.of(System.getProperty("java.io.tmpdir")));
    }

    /**
     * Creates the file of a body in a directory that others may share, such as the temporary directory, readable
     * and writable by the user running the application alone: with POSIX permissions, or with an access control list
     * that grants only the owner, as on Windows. A file system with neither cannot keep the body from the others, so
     * no file is created there, and the body is not spooled.
     *
     * @param directory The directory of the file
     * @return The file
     * @throws IOException When the file cannot be created, or restricted to its owner
     */
    static Path createFile(Path directory) throws IOException {
        Set<String> views = directory.getFileSystem().supportedFileAttributeViews();
        if (views.contains("posix")) {
            return Files.createTempFile(directory, PREFIX, ".tmp",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        if (!views.contains("acl")) {
            throw new IOException("Cannot restrict the spooled body of a response to the user running the application: "
                + "the file system has neither POSIX permissions nor access control lists");
        }
        // the access control list is replaced while the file is still empty, or the file is deleted
        Path spooled = Files.createTempFile(directory, PREFIX, ".tmp"); // NOSONAR
        try {
            AclFileAttributeView acl = Files.getFileAttributeView(spooled, AclFileAttributeView.class);
            if (acl == null) {
                throw new IOException("The file has no access control list");
            }
            acl.setAcl(List.of(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(acl.getOwner())
                .setPermissions(OWNER_PERMISSIONS)
                .build()));
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(spooled);
            throw new IOException("Cannot restrict the spooled body of a response to the user running the application", e);
        }
        return spooled;
    }
}
