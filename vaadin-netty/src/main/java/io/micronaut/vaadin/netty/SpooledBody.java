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
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;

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
        // only the user running the application may read the file: the temporary directory is shared
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            return Files.createTempFile(PREFIX, ".tmp", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        // without POSIX permissions, the file is restricted to its owner below, or deleted when it cannot be
        File spooled = Files.createTempFile(PREFIX, ".tmp").toFile(); // NOSONAR
        // both calls run: each narrows its own permission
        boolean readable = spooled.setReadable(true, true);
        boolean writable = spooled.setWritable(true, true);
        if (!readable || !writable) {
            Files.deleteIfExists(spooled.toPath());
            throw new IOException("Cannot restrict the spooled body of a response to the user running the application");
        }
        return spooled.toPath();
    }
}
