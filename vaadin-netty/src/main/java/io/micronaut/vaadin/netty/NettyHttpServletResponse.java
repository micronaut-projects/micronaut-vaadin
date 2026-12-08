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
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A response of the servlet API that buffers what Vaadin writes, then becomes a response of Micronaut.
 * Vaadin's responses to the browser are small, except for static files.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
final class NettyHttpServletResponse implements HttpServletResponse {

    private static final String CHARSET = "charset";

    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final List<Cookie> cookies = new ArrayList<>();
    private final SpooledBody body = new SpooledBody();
    private int status = SC_OK;
    private @Nullable String contentType;
    private @Nullable String characterEncoding;
    private Locale locale = Locale.getDefault();
    private @Nullable PrintWriter writer;
    private @Nullable ServletOutputStream outputStream;

    /**
     * @return The response for Micronaut
     */
    MutableHttpResponse<Object> toHttpResponse() {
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
    void discard() {
        body.discard();
    }

    @Override
    public void addCookie(Cookie cookie) {
        cookies.add(cookie);
    }

    @Override
    public boolean containsHeader(String name) {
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
    public void sendError(int sc, @Nullable String msg) {
        resetBuffer();
        status = sc;
        if (msg != null) {
            setContentType("text/plain");
            byte[] message = msg.getBytes(StandardCharsets.UTF_8);
            try {
                body.write(message, 0, message.length);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Override
    public void sendError(int sc) {
        sendError(sc, null);
    }

    @Override
    public void sendRedirect(String location, int sc, boolean clearBuffer) {
        if (clearBuffer) {
            resetBuffer();
        }
        status = sc;
        setHeader(HttpHeaders.LOCATION, location);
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
    public void setHeader(String name, @Nullable String value) {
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
    public void addHeader(String name, String value) {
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
    public void setStatus(int sc) {
        this.status = sc;
    }

    @Override
    public int getStatus() {
        return status;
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
        return headers.keySet();
    }

    @Override
    public String getCharacterEncoding() {
        return characterEncoding == null ? StandardCharsets.ISO_8859_1.name() : characterEncoding;
    }

    @Override
    public @Nullable String getContentType() {
        if (contentType == null) {
            return null;
        }
        return characterEncoding == null ? contentType : contentType + ";charset=" + characterEncoding;
    }

    @Override
    public ServletOutputStream getOutputStream() {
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
                    body.write(b);
                }

                @Override
                public void write(byte[] bytes, int offset, int length) throws IOException {
                    body.write(bytes, offset, length);
                }
            };
        }
        return outputStream;
    }

    @Override
    public PrintWriter getWriter() {
        if (outputStream != null) {
            throw new IllegalStateException("getOutputStream() has already been called");
        }
        if (writer == null) {
            if (characterEncoding == null) {
                characterEncoding = StandardCharsets.UTF_8.name();
            }
            writer = new PrintWriter(new OutputStreamWriter(body, Charset.forName(characterEncoding)));
        }
        return writer;
    }

    @Override
    public void setCharacterEncoding(@Nullable String charset) {
        if (writer == null) {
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
    public void setContentType(@Nullable String type) {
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
    public void flushBuffer() {
        if (writer != null) {
            writer.flush();
        }
    }

    @Override
    public void resetBuffer() {
        if (writer != null) {
            writer.flush();
        }
        body.reset();
    }

    @Override
    public boolean isCommitted() {
        return false;
    }

    @Override
    public void reset() {
        resetBuffer();
        headers.clear();
        cookies.clear();
        status = SC_OK;
        contentType = null;
    }

    @Override
    public void setLocale(Locale locale) {
        this.locale = locale;
    }

    @Override
    public Locale getLocale() {
        return locale;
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
        StringBuilder header = new StringBuilder(cookie.getName()).append('=').append(cookie.getValue() == null ? "" : cookie.getValue());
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
        String sameSite = cookie.getAttribute("SameSite");
        if (sameSite != null) {
            header.append("; SameSite=").append(sameSite);
        }
        return header.toString();
    }
}
