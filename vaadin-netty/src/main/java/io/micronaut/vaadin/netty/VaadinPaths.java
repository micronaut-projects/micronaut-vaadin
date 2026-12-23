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

import com.vaadin.flow.server.Constants;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * Splits the paths of requests as a servlet container does: into the context path of the server, the path of the
 * servlet, and the rest, decoded.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class VaadinPaths {

    private static final String PATH_SEPARATOR = "/";
    private static final String VAADIN_PATH = PATH_SEPARATOR + Constants.VAADIN_MAPPING.substring(0, Constants.VAADIN_MAPPING.length() - 1);
    private static final String PUSH_PATH = VAADIN_PATH + "/push";

    private final String contextPath;
    private final String prefix;

    /**
     * @param contextPath The context path of the server, if it has one
     * @param urlMapping  The mapping of Vaadin: {@code /*}, or a path that ends with {@code /*}
     */
    VaadinPaths(@Nullable String contextPath, String urlMapping) {
        this.contextPath = contextPathOf(contextPath);
        this.prefix = prefixOf(urlMapping);
    }

    /**
     * @return The context path, empty for the root
     */
    String contextPath() {
        return contextPath;
    }

    /**
     * @return The path under which Vaadin serves its views, empty when Vaadin serves the root
     */
    String prefix() {
        return prefix;
    }

    /**
     * @param path The path of a request
     * @return The path below the context path, encoded as in the request
     */
    String relative(String path) {
        if (!contextPath.isEmpty() && (path.equals(contextPath) || path.startsWith(contextPath + PATH_SEPARATOR))) {
            String relative = path.substring(contextPath.length());
            return relative.isEmpty() ? PATH_SEPARATOR : relative;
        }
        return path;
    }

    /**
     * @param path The path of a request, encoded
     * @return The path below the context path, decoded: what {@code vaadin.exclude-urls} is matched against. A path that
     * cannot be decoded is returned as it is, so that it can still be excluded: Vaadin refuses it otherwise
     */
    String decodedRelative(String path) {
        String relative = relative(path);
        try {
            return decode(relative);
        } catch (IllegalArgumentException e) {
            return relative;
        }
    }

    /**
     * @param path The path of a WebSocket upgrade
     * @return Whether it is the path of Vaadin's push: {@code /VAADIN/push} below the prefix of the mapping
     */
    boolean isPushPath(String path) {
        return relative(path).equals(prefix + PUSH_PATH);
    }

    /**
     * @param path The path of a request, encoded
     * @return The decoded path of the servlet, and the rest
     * @throws IllegalArgumentException if the path is malformed or ambiguous, which servlet containers answer with 400
     */
    ServletPath split(String path) {
        String decoded = decode(relative(path));
        String servletPath = servletPath(decoded);
        return new ServletPath(servletPath, decoded.length() == servletPath.length() ? null : decoded.substring(servletPath.length()));
    }

    private String servletPath(String path) {
        if (prefix.isEmpty()) {
            return "";
        }
        if (path.equals(prefix) || path.startsWith(prefix + PATH_SEPARATOR)) {
            return prefix;
        }
        // the frontend resources of Vaadin, under /VAADIN whatever the mapping of the views
        return VAADIN_PATH;
    }

    /**
     * Decodes a path, in which a plus sign stands for itself. A path whose decoded form could be read as another path
     * is refused, as Jetty and Tomcat do: one with an encoded separator, a control character, or a dot segment.
     */
    static String decode(String path) {
        String decoded = decodeUtf8(unescape(ByteBuffer.wrap(path.getBytes(StandardCharsets.UTF_8))));
        for (String segment : decoded.split(PATH_SEPARATOR)) {
            if (segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException("Dot segment in the path");
            }
        }
        return decoded;
    }

    private static ByteBuffer unescape(ByteBuffer path) {
        ByteBuffer unescaped = ByteBuffer.allocate(path.remaining());
        while (path.hasRemaining()) {
            byte b = path.get();
            if (b == '%') {
                b = readEscape(path);
            }
            if (b >= 0 && b < ' ' || b == 0x7F) {
                throw new IllegalArgumentException("Control character in the path");
            }
            unescaped.put(b);
        }
        return unescaped.flip();
    }

    /**
     * @param path A path, positioned after a percent sign
     * @return The byte that the two hexadecimal digits stand for
     */
    private static byte readEscape(ByteBuffer path) {
        int high = readDigit(path);
        int low = readDigit(path);
        byte b = (byte) (high << 4 | low);
        if (b == '/' || b == '\\') {
            throw new IllegalArgumentException("Encoded separator in the path");
        }
        return b;
    }

    private static int readDigit(ByteBuffer path) {
        int digit = path.hasRemaining() ? Character.digit(path.get(), 16) : -1;
        if (digit < 0) {
            throw new IllegalArgumentException("Malformed escape in the path");
        }
        return digit;
    }

    private static String decodeUtf8(ByteBuffer bytes) {
        try {
            // a strict decoder: it fails on bytes that are not UTF-8
            return StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("The path is not UTF-8", e);
        }
    }

    private static String contextPathOf(@Nullable String contextPath) {
        if (contextPath == null || contextPath.isEmpty() || PATH_SEPARATOR.equals(contextPath)) {
            return "";
        }
        String path = contextPath.startsWith(PATH_SEPARATOR) ? contextPath : PATH_SEPARATOR + contextPath;
        return path.endsWith(PATH_SEPARATOR) ? path.substring(0, path.length() - 1) : path;
    }

    private static String prefixOf(String mapping) {
        if ("/*".equals(mapping) || PATH_SEPARATOR.equals(mapping)) {
            return "";
        }
        if (!mapping.startsWith(PATH_SEPARATOR) || !mapping.endsWith("/*")) {
            throw new IllegalArgumentException("vaadin.url-mapping must be /* or a path ending with /*, such as /ui/*: " + mapping);
        }
        return mapping.substring(0, mapping.length() - 2);
    }

    /**
     * The path of a request below the context path, as the servlet API splits it.
     *
     * @param servletPath The path of the servlet
     * @param pathInfo    The rest, if any
     */
    record ServletPath(String servletPath, @Nullable String pathInfo) {
    }
}
