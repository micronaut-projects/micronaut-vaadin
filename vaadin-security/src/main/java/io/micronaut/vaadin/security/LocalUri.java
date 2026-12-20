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
package io.micronaut.vaadin.security;

import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;

/**
 * The path and query of a request, as a relative URI for the authentication fetchers.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class LocalUri {

    private static final String PATH_SEPARATOR = "/";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private LocalUri() {
    }

    /**
     * The path and query of a request, from the decoded parts of its path that the servlet container gives:
     * the path is encoded again, and anything but an absolute path without dot segments, such as
     * {@code //host/path}, falls back to the root.
     *
     * @param contextPath The context path, as {@code HttpServletRequest.getContextPath()} gives it
     * @param servletPath The servlet path, as {@code HttpServletRequest.getServletPath()} gives it
     * @param pathInfo The path info, as {@code HttpServletRequest.getPathInfo()} gives it
     * @param query The raw query, if any
     * @return A relative URI
     */
    static String of(@Nullable String contextPath, @Nullable String servletPath, @Nullable String pathInfo, @Nullable String query) {
        String path = nullToEmpty(contextPath) + nullToEmpty(servletPath) + nullToEmpty(pathInfo);
        if (path.isEmpty()) {
            path = PATH_SEPARATOR;
        }
        if (!isPlainAbsolutePath(path)) {
            return PATH_SEPARATOR;
        }
        String encodedPath = encodePath(path);
        if (query == null) {
            return encodedPath;
        }
        String combined = encodedPath + "?" + query;
        try {
            new URI(combined);
            return combined;
        } catch (URISyntaxException _) {
            return encodedPath;
        }
    }

    private static boolean isPlainAbsolutePath(String path) {
        if (!path.startsWith(PATH_SEPARATOR) || path.startsWith("//")) {
            return false;
        }
        for (String segment : path.split(PATH_SEPARATOR, -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Percent-encodes a decoded path, keeping the separators of its segments.
     */
    private static String encodePath(String path) {
        byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder(bytes.length);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if (isPathCharacter(c)) {
                encoded.append((char) c);
            } else {
                encoded.append('%').append(HEX[c >> 4]).append(HEX[c & 0xF]);
            }
        }
        return encoded.toString();
    }

    /**
     * The characters of a path segment of RFC 3986 that need no encoding, but {@code ;}, which starts the
     * parameters of a segment, and the separator {@code /}.
     */
    private static boolean isPathCharacter(int c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
            || "/-._~!$&'()*+,=:@".indexOf(c) >= 0;
    }

    private static String nullToEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }
}
