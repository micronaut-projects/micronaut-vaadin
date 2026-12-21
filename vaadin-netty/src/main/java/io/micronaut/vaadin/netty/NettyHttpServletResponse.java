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
import io.micronaut.http.HttpResponse;
import io.micronaut.http.MutableHttpResponse;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A response of the servlet API that buffers what Vaadin writes, then becomes a response of Micronaut.
 * Vaadin's responses to the browser are small, except for static files.
 *
 * <p>As the servlet specification requires, once the response is committed, by {@link #sendRedirect}, {@link #sendError},
 * {@link #flushBuffer}, a flush of its writer or output stream, or when it is sent, changes to its status, headers, cookies, content type, character encoding and
 * locale are ignored.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyHttpServletResponse implements HttpServletResponse {

    private static final String CHARSET = "charset";
    private static final String TOKEN_SEPARATORS = "()<>@,;:\\\"/[]?={} \t";

    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final List<Cookie> cookies = new ArrayList<>();
    private final SpooledBody body = new SpooledBody();
    private int status = SC_OK;
    private @Nullable String contentType;
    private @Nullable String characterEncoding;
    private Locale locale = Locale.getDefault();
    private @Nullable CommittingWriter writer;
    private @Nullable ServletOutputStream outputStream;
    private boolean committed;

    /**
     * @return The response for Micronaut
     */
    synchronized MutableHttpResponse<Object> toHttpResponse() {
        try {
            return newHttpResponse();
        } catch (RuntimeException e) {
            // a response that cannot be sent deletes what it spooled
            body.discard();
            throw e;
        }
    }

    private MutableHttpResponse<Object> newHttpResponse() {
        // a writer swallows the failures of the body: a page it failed to write is not sent truncated
        if (writer != null && writer.checkError()) {
            throw new UncheckedIOException(new IOException("Vaadin failed to write the response"));
        }
        committed = true;
        MutableHttpResponse<Object> response = HttpResponse.ok().status(status);
        headers.forEach((name, values) -> values.forEach(value -> response.getHeaders().add(name, value)));
        String fullContentType = getContentType();
        if (fullContentType != null) {
            response.getHeaders().set(HttpHeaders.CONTENT_TYPE, fullContentType);
        }
        for (Cookie cookie : cookies) {
            response.getHeaders().add(HttpHeaders.SET_COOKIE, setCookieHeader(cookie));
        }
        if (body.isSpooled()) {
            // a large body is sent from its file, which is deleted once it is sent
            response.getHeaders().set(HttpHeaders.CONTENT_LENGTH, Long.toString(body.size()));
            response.body(body.toInputStream());
        } else if (body.size() > 0) {
            response.body(body.toByteArray());
        }
        return response;
    }

    /**
     * Deletes what the body spooled to a file, when the response is not sent.
     */
    synchronized void discard() {
        body.discard();
    }

    /**
     * @return Whether the body was spooled to a file
     */
    synchronized boolean isSpooled() {
        return body.isSpooled();
    }

    /**
     * @return The file the body was spooled to, if any
     */
    synchronized @Nullable Path spoolFile() {
        return body.file();
    }

    @Override
    public synchronized void addCookie(Cookie cookie) {
        validateCookie(cookie);
        if (committed) {
            return;
        }
        cookies.add(cookie);
    }

    @Override
    public synchronized boolean containsHeader(String name) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            return contentType != null;
        }
        return headers.containsKey(name);
    }

    @Override
    public String encodeURL(String url) {
        return url;
    }

    @Override
    public String encodeRedirectURL(String url) {
        return url;
    }

    @Override
    public synchronized void sendError(int sc, @Nullable String msg) {
        checkNotCommitted();
        resetBuffer();
        status = sc;
        if (msg != null) {
            setContentType("text/plain");
            // the message is written in the charset the response declares: the one a writer already uses, or UTF-8
            byte[] message = msg.getBytes(errorCharset());
            try {
                body.write(message, 0, message.length);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        committed = true;
    }

    private Charset errorCharset() {
        if (characterEncoding != null) {
            try {
                return Charset.forName(characterEncoding);
            } catch (IllegalArgumentException e) {
                // an unknown charset, which no writer uses, as getWriter() would have failed: UTF-8 replaces it
            }
        }
        characterEncoding = StandardCharsets.UTF_8.name();
        return StandardCharsets.UTF_8;
    }

    @Override
    public synchronized void sendError(int sc) {
        sendError(sc, null);
    }

    @Override
    public synchronized void sendRedirect(String location, int sc, boolean clearBuffer) {
        checkNotCommitted();
        if (clearBuffer) {
            resetBuffer();
        }
        status = sc;
        setHeader(HttpHeaders.LOCATION, location);
        committed = true;
    }

    @Override
    public void setDateHeader(String name, long date) {
        setHeader(name, formatDate(date));
    }

    @Override
    public void addDateHeader(String name, long date) {
        addHeader(name, formatDate(date));
    }

    @Override
    public synchronized void setHeader(String name, @Nullable String value) {
        if (committed) {
            return;
        }
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            setContentType(value);
        } else if (value == null) {
            headers.remove(name);
        } else {
            List<String> values = new ArrayList<>();
            values.add(value);
            headers.put(name, values);
        }
    }

    @Override
    public synchronized void addHeader(String name, String value) {
        if (committed) {
            return;
        }
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            setContentType(value);
        } else {
            headers.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
        }
    }

    @Override
    public void setIntHeader(String name, int value) {
        setHeader(name, String.valueOf(value));
    }

    @Override
    public void addIntHeader(String name, int value) {
        addHeader(name, String.valueOf(value));
    }

    @Override
    public synchronized void setStatus(int sc) {
        if (committed) {
            return;
        }
        this.status = sc;
    }

    @Override
    public synchronized int getStatus() {
        return status;
    }

    @Override
    public synchronized @Nullable String getHeader(String name) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            return getContentType();
        }
        List<String> values = headers.get(name);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }

    @Override
    public synchronized Collection<String> getHeaders(String name) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            String value = getContentType();
            return value == null ? List.of() : List.of(value);
        }
        List<String> values = headers.get(name);
        return values == null ? List.of() : List.copyOf(values);
    }

    @Override
    public synchronized Collection<String> getHeaderNames() {
        Set<String> names = new LinkedHashSet<>(headers.keySet());
        if (contentType != null) {
            names.add(HttpHeaders.CONTENT_TYPE);
        }
        return Collections.unmodifiableSet(names);
    }

    @Override
    public synchronized String getCharacterEncoding() {
        return characterEncoding == null ? StandardCharsets.ISO_8859_1.name() : characterEncoding;
    }

    @Override
    public synchronized @Nullable String getContentType() {
        if (contentType == null) {
            return null;
        }
        return characterEncoding == null ? contentType : contentType + ";charset=" + characterEncoding;
    }

    @Override
    public synchronized ServletOutputStream getOutputStream() {
        if (writer != null) {
            throw new IllegalStateException("getWriter() has already been called");
        }
        if (outputStream == null) {
            outputStream = new ServletOutputStream() {
                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setWriteListener(WriteListener writeListener) {
                    throw new UnsupportedOperationException("Not supported by Vaadin on the Netty server of Micronaut");
                }

                @Override
                public void write(int b) throws IOException {
                    synchronized (NettyHttpServletResponse.this) {
                        body.write(b);
                    }
                }

                @Override
                public void write(byte[] bytes, int offset, int length) throws IOException {
                    synchronized (NettyHttpServletResponse.this) {
                        body.write(bytes, offset, length);
                    }
                }

                @Override
                public void flush() throws IOException {
                    synchronized (NettyHttpServletResponse.this) {
                        body.flush();
                        // a servlet that flushes its output commits the response, as flushBuffer() does
                        committed = true;
                    }
                }
            };
        }
        return outputStream;
    }

    @Override
    public synchronized PrintWriter getWriter() {
        if (outputStream != null) {
            throw new IllegalStateException("getOutputStream() has already been called");
        }
        if (writer == null) {
            if (characterEncoding == null) {
                // the writer uses the encoding the response reports, which then goes with the content type
                characterEncoding = getCharacterEncoding();
            }
            writer = new CommittingWriter(new OutputStreamWriter(body, Charset.forName(characterEncoding)));
        }
        return writer;
    }

    @Override
    public synchronized void setCharacterEncoding(@Nullable String charset) {
        if (!committed && writer == null) {
            this.characterEncoding = charset;
        }
    }

    @Override
    public void setContentLength(int len) {
        // the length of the buffered body is used
    }

    @Override
    public void setContentLengthLong(long len) {
        // the length of the buffered body is used
    }

    @Override
    public synchronized void setContentType(@Nullable String type) {
        if (committed) {
            return;
        }
        if (type == null) {
            contentType = null;
            return;
        }
        // the charset parameter, quoted or not, becomes the character encoding; the other parameters stay
        StringBuilder mediaType = new StringBuilder();
        for (String parameter : splitParameters(type)) {
            int equals = parameter.indexOf('=');
            if (!mediaType.isEmpty() && equals > 0
                && CHARSET.equalsIgnoreCase(parameter.substring(0, equals).trim())) {
                setCharacterEncoding(unquote(parameter.substring(equals + 1).trim()));
            } else if (mediaType.isEmpty()) {
                mediaType.append(parameter);
            } else {
                mediaType.append(';').append(parameter);
            }
        }
        contentType = mediaType.toString();
    }

    @Override
    public void setBufferSize(int size) {
        // the whole response is buffered
    }

    @Override
    public int getBufferSize() {
        return SpooledBody.DEFAULT_THRESHOLD;
    }

    @Override
    public synchronized void flushBuffer() {
        if (writer != null) {
            writer.flush();
        }
        committed = true;
    }

    @Override
    public synchronized void resetBuffer() {
        checkNotCommitted();
        if (writer != null) {
            writer.flushToBody();
        }
        body.reset();
    }

    @Override
    public synchronized boolean isCommitted() {
        return committed;
    }

    @Override
    public synchronized void reset() {
        checkNotCommitted();
        resetBuffer();
        headers.clear();
        cookies.clear();
        status = SC_OK;
        contentType = null;
        // the output mode is cleared too: getWriter(), reset(), then getOutputStream() is valid; the old writer or stream is stale
        writer = null;
        outputStream = null;
        characterEncoding = null;
        locale = Locale.getDefault();
    }

    @Override
    public synchronized void setLocale(Locale locale) {
        if (committed) {
            return;
        }
        this.locale = locale;
    }

    @Override
    public synchronized Locale getLocale() {
        return locale;
    }

    private void checkNotCommitted() {
        if (committed) {
            throw new IllegalStateException("The response is already committed");
        }
    }

    /**
     * @return The media type, then its parameters, split at the semicolons outside quotes, trimmed
     */
    private static List<String> splitParameters(String type) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        boolean escaped = false;
        for (int i = 0; i < type.length(); i++) {
            char c = type.charAt(i);
            if (escaped) {
                // the character after a backslash in a quoted string is literal
                escaped = false;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == '\\' && quoted) {
                escaped = true;
            } else if (c == ';' && !quoted) {
                addPart(parts, current);
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        addPart(parts, current);
        return parts;
    }

    private static void addPart(List<String> parts, CharSequence part) {
        String trimmed = part.toString().trim();
        if (!trimmed.isEmpty()) {
            parts.add(trimmed);
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1).replaceAll("\\\\(.)", "$1");
        }
        return value;
    }

    private static String formatDate(long date) {
        return DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(date).atZone(ZoneOffset.UTC));
    }

    private static String setCookieHeader(Cookie cookie) {
        // a cookie may change after it was added
        validateCookie(cookie);
        String value = cookie.getValue() == null ? "" : cookie.getValue();
        StringBuilder header = new StringBuilder(cookie.getName()).append('=').append(value);
        if (cookie.getPath() != null) {
            header.append("; Path=").append(cookie.getPath());
        }
        if (cookie.getDomain() != null) {
            header.append("; Domain=").append(cookie.getDomain());
        }
        if (cookie.getMaxAge() >= 0) {
            header.append("; Max-Age=").append(cookie.getMaxAge());
        }
        if (cookie.getSecure()) {
            header.append("; Secure");
        }
        if (cookie.isHttpOnly()) {
            header.append("; HttpOnly");
        }
        for (Map.Entry<String, String> attribute : cookie.getAttributes().entrySet()) {
            String attrName = attribute.getKey();
            if (isStandardCookieAttribute(attrName)) {
                continue;
            }
            String attrValue = attribute.getValue();
            if (attrValue == null || attrValue.isEmpty()) {
                header.append("; ").append(attrName);
            } else {
                header.append("; ").append(attrName).append('=').append(attrValue);
            }
        }
        return header.toString();
    }

    private static boolean isStandardCookieAttribute(String name) {
        return "Path".equalsIgnoreCase(name)
            || "Domain".equalsIgnoreCase(name)
            || "Max-Age".equalsIgnoreCase(name)
            || "Secure".equalsIgnoreCase(name)
            || "HttpOnly".equalsIgnoreCase(name);
    }

    /**
     * Validates a cookie as RFC 6265 does: its name is a token, its value consists of cookie-octets, optionally quoted,
     * and its attributes have token names and values without control characters or semicolons.
     *
     * @param cookie The cookie
     */
    private static void validateCookie(Cookie cookie) {
        if (!isToken(cookie.getName())) {
            throw new IllegalArgumentException("Invalid cookie name");
        }
        String value = cookie.getValue();
        if (value != null && !isCookieValue(value)) {
            throw new IllegalArgumentException("Invalid cookie value for cookie " + cookie.getName());
        }
        if (cookie.getPath() != null && !isAttributeValue(cookie.getPath())) {
            throw new IllegalArgumentException("Invalid cookie path for cookie " + cookie.getName());
        }
        if (cookie.getDomain() != null && !isAttributeValue(cookie.getDomain())) {
            throw new IllegalArgumentException("Invalid cookie domain for cookie " + cookie.getName());
        }
        for (Map.Entry<String, String> attribute : cookie.getAttributes().entrySet()) {
            if (!isToken(attribute.getKey())) {
                throw new IllegalArgumentException("Invalid cookie attribute name for cookie " + cookie.getName());
            }
            String attrValue = attribute.getValue();
            if (attrValue != null && !isAttributeValue(attrValue)) {
                throw new IllegalArgumentException("Invalid cookie attribute value of " + attribute.getKey() + " for cookie " + cookie.getName());
            }
        }
    }

    // RFC 7230 token: visible ASCII characters except separators
    private static boolean isToken(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c >= 0x7F || TOKEN_SEPARATORS.indexOf(c) >= 0) {
                return false;
            }
        }
        return true;
    }

    // RFC 6265 cookie-value: *cookie-octet / ( DQUOTE *cookie-octet DQUOTE )
    private static boolean isCookieValue(String value) {
        int start = 0;
        int end = value.length();
        if (end >= 2 && value.charAt(0) == '"' && value.charAt(end - 1) == '"') {
            start = 1;
            end--;
        }
        for (int i = start; i < end; i++) {
            char c = value.charAt(i);
            boolean octet = c == 0x21
                || c >= 0x23 && c <= 0x2B
                || c >= 0x2D && c <= 0x3A
                || c >= 0x3C && c <= 0x5B
                || c >= 0x5D && c <= 0x7E;
            if (!octet) {
                return false;
            }
        }
        return true;
    }

    // RFC 6265 av-octet: any visible ASCII character or space except a semicolon
    private static boolean isAttributeValue(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c >= 0x7F || c == ';') {
                return false;
            }
        }
        return true;
    }

    /**
     * A writer whose flush commits the response, as {@link #flushBuffer()} does. The response flushes it into the
     * body without committing, with {@link #flushToBody()}, before the body is reset.
     */
    private final class CommittingWriter extends PrintWriter {

        CommittingWriter(OutputStreamWriter out) {
            super(out);
        }

        void flushToBody() {
            super.flush();
        }

        @Override
        public void flush() {
            super.flush();
            // the lock of the response is taken once the lock of the writer is released, as reset() takes them the other way
            synchronized (NettyHttpServletResponse.this) {
                committed = true;
            }
        }
    }
}
