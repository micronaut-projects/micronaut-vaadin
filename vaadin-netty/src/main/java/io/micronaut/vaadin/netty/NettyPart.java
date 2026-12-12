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

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.MediaType;
import jakarta.servlet.http.Part;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A part of a multipart request, such as an uploaded file, read into a temporary file before Vaadin
 * handles the request. The file is deleted once the response is sent.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyPart implements Part {

    private final String name;
    private final @Nullable String fileName;
    private final @Nullable String contentType;
    private final Path file;
    private final Map<String, List<String>> headers;
    private final List<String> headerNames;

    NettyPart(String name, @Nullable String fileName, @Nullable String contentType, Path file) {
        this(name, fileName, contentType, file, defaultHeaders(name, fileName, contentType));
    }

    /**
     * @param name        The name of the part
     * @param fileName    The name of the submitted file, if the part is a file
     * @param contentType The content type of the part
     * @param file        The file that holds the content of the part
     * @param headers     The headers of the part, by name, in the order they were sent
     */
    NettyPart(String name, @Nullable String fileName, @Nullable String contentType, Path file, Map<String, List<String>> headers) {
        this.name = name;
        this.fileName = fileName;
        this.contentType = contentType;
        this.file = file;
        Map<String, List<String>> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.forEach((header, values) -> copy.computeIfAbsent(header, _ -> new ArrayList<>()).addAll(values));
        copy.replaceAll((header, values) -> List.copyOf(values));
        this.headers = copy;
        this.headerNames = List.copyOf(headers.keySet());
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return Files.newInputStream(file);
    }

    @Override
    public @Nullable String getContentType() {
        return contentType;
    }

    /**
     * @return The charset of the content type of the part, if it names one
     */
    Optional<Charset> charset() {
        return contentType == null ? Optional.empty() : MediaType.of(contentType).getCharset();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public @Nullable String getSubmittedFileName() {
        return fileName;
    }

    @Override
    public long getSize() {
        try {
            return Files.size(file);
        } catch (IOException _) {
            return -1;
        }
    }

    /**
     * Copies the content of the part to a file. A relative name is resolved against the directory of the uploaded
     * parts, the location of the multipart configuration of a servlet container.
     *
     * @param fileName The name of the file
     * @throws IOException If the file cannot be written
     */
    @Override
    public void write(String fileName) throws IOException {
        Path destination = Path.of(fileName);
        if (!destination.isAbsolute()) {
            destination = file.resolveSibling(destination);
        }
        Files.copy(file, destination, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public void delete() throws IOException {
        Files.deleteIfExists(file);
    }

    @Override
    public @Nullable String getHeader(String name) {
        List<String> values = headers.get(name);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }

    @Override
    public Collection<String> getHeaders(String name) {
        return headers.getOrDefault(name, List.of());
    }

    @Override
    public Collection<String> getHeaderNames() {
        return headerNames;
    }

    private static Map<String, List<String>> defaultHeaders(String name, @Nullable String fileName, @Nullable String contentType) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        String disposition = "form-data; name=\"" + name + "\"";
        headers.put(HttpHeaders.CONTENT_DISPOSITION, List.of(fileName == null ? disposition : disposition + "; filename=\"" + fileName + "\""));
        if (contentType != null) {
            headers.put(HttpHeaders.CONTENT_TYPE, List.of(contentType));
        }
        return headers;
    }
}
