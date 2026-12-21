package io.micronaut.vaadin.netty;

import io.micronaut.http.HttpHeaders;
import io.micronaut.http.MutableHttpResponse;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The response of the servlet facade, which buffers what Vaadin writes into a response of Micronaut.
 */
class NettyHttpServletResponseTest {

    @Test
    void statusAndHeadersReachTheMicronautResponse() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        response.setStatus(HttpServletResponse.SC_CREATED);
        response.setHeader("X-One", "1");
        response.addHeader("X-Many", "a");
        response.addHeader("x-many", "b");
        response.setIntHeader("X-Int", 7);
        response.addIntHeader("X-Int", 8);
        response.setDateHeader("X-Date", 0);
        response.addDateHeader("X-Date", 1000);

        assertTrue(response.containsHeader("x-one"));
        assertEquals("1", response.getHeader("X-One"));
        assertEquals(List.of("a", "b"), List.copyOf(response.getHeaders("X-Many")));
        assertEquals(List.of("7", "8"), List.copyOf(response.getHeaders("X-Int")));
        assertEquals("Thu, 1 Jan 1970 00:00:00 GMT", response.getHeader("X-Date"));
        assertTrue(response.getHeaderNames().contains("X-One"));

        response.setHeader("X-One", null);
        assertFalse(response.containsHeader("X-One"));
        assertNull(response.getHeader("X-Missing"));

        MutableHttpResponse<?> micronaut = response.toHttpResponse();
        assertEquals(201, micronaut.code());
        assertEquals(List.of("a", "b"), micronaut.getHeaders().getAll("X-Many"));
    }

    @Test
    void theContentTypeCarriesTheCharacterEncoding() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        assertEquals("ISO-8859-1", response.getCharacterEncoding());
        assertNull(response.getContentType());

        response.setContentType("text/html; charset=UTF-8");
        assertEquals("UTF-8", response.getCharacterEncoding());
        assertEquals("text/html;charset=UTF-8", response.getContentType());

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-16");
        assertEquals("application/json;charset=UTF-16", response.getContentType().replace(" ", ""));
        assertEquals("application/json;charset=UTF-16",
            response.toHttpResponse().getHeaders().get(HttpHeaders.CONTENT_TYPE).replace(" ", ""));

        // once sent, the response is committed: clearing them has no effect
        response.setContentType(null);
        assertEquals("application/json;charset=UTF-16", response.getContentType().replace(" ", ""));

        NettyHttpServletResponse cleared = new NettyHttpServletResponse();
        cleared.setContentType("text/html; charset=UTF-8");
        cleared.setContentType(null);
        cleared.setCharacterEncoding((String) null);
        assertNull(cleared.getContentType());
    }

    @Test
    void aQuotedCharsetAndTheOtherParametersOfTheContentType() throws IOException {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.setContentType("text/plain; charset=\"UTF-8\"");
        assertEquals("UTF-8", response.getCharacterEncoding());
        assertEquals("text/plain;charset=UTF-8", response.getContentType());
        response.getWriter().print("é");
        assertArrayEquals("é".getBytes(StandardCharsets.UTF_8), (byte[]) response.toHttpResponse().body());

        NettyHttpServletResponse other = new NettyHttpServletResponse();
        other.setContentType("text/html; charset=UTF-16; format=\"a;b\"");
        assertEquals("UTF-16", other.getCharacterEncoding());
        assertEquals("text/html;format=\"a;b\";charset=UTF-16", other.getContentType());
    }

    @Test
    void aLargeBodyIsSpooledToAFileThatIsDeletedOnceItIsSent() throws IOException {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        byte[] chunk = new byte[64 * 1024];
        Arrays.fill(chunk, (byte) 'x');
        ServletOutputStream out = response.getOutputStream();
        int chunks = SpooledBody.DEFAULT_THRESHOLD / chunk.length + 2;
        for (int i = 0; i < chunks; i++) {
            out.write(chunk);
        }

        MutableHttpResponse<?> micronaut = response.toHttpResponse();
        assertEquals(String.valueOf((long) chunks * chunk.length), micronaut.getHeaders().get(HttpHeaders.CONTENT_LENGTH));
        try (InputStream in = assertInstanceOf(InputStream.class, micronaut.body())) {
            assertEquals((long) chunks * chunk.length, in.transferTo(OutputStream.nullOutputStream()));
        }
    }

    @Test
    void aSpooledBodyIsDeletedWhenItIsResetOrDiscarded() throws IOException {
        SpooledBody body = new SpooledBody(4);
        body.write("hello".getBytes(StandardCharsets.US_ASCII));
        assertTrue(body.isSpooled());
        body.reset();
        assertFalse(body.isSpooled());
        assertEquals(0, body.size());
        body.write("hi".getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals("hi".getBytes(StandardCharsets.US_ASCII), body.toByteArray());
        body.write("there".getBytes(StandardCharsets.US_ASCII));
        assertTrue(body.isSpooled());
        body.discard();
        assertFalse(body.isSpooled());
    }

    @Test
    void aPageTheWriterFailedToWriteIsNotSent() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        PrintWriter writer = response.getWriter();
        writer.print("<html>");
        writer.close();
        // the writer swallows the failure, and remembers it
        writer.print("</html>");
        assertThrows(UncheckedIOException.class, response::toHttpResponse);
    }

    @Test
    void theWriterBecomesTheBody() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.setCharacterEncoding("UTF-8");
        PrintWriter writer = response.getWriter();
        writer.print("héllo");
        assertEquals(response.getWriter(), writer);
        assertThrows(IllegalStateException.class, response::getOutputStream);

        assertArrayEquals("héllo".getBytes(StandardCharsets.UTF_8), (byte[]) response.toHttpResponse().body());
    }

    @Test
    void theOutputStreamBecomesTheBody() throws IOException {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        ServletOutputStream out = response.getOutputStream();
        out.write('a');
        out.write("bcd".getBytes(StandardCharsets.US_ASCII), 1, 2);
        assertTrue(out.isReady());
        // the body is buffered: there is no asynchronous writing to listen to
        assertThrows(UnsupportedOperationException.class, () -> out.setWriteListener(null));
        assertThrows(IllegalStateException.class, response::getWriter);

        response.setContentLength(3);
        response.setContentLengthLong(3);
        assertArrayEquals("acd".getBytes(StandardCharsets.US_ASCII), (byte[]) response.toHttpResponse().body());
    }

    @Test
    void theBufferCanBeResetUntilCommitted() throws IOException {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.setBufferSize(1024);
        assertTrue(response.getBufferSize() >= 0);
        response.getOutputStream().write('x');
        response.setHeader("X-One", "1");
        response.resetBuffer();
        assertFalse(response.isCommitted());
        response.reset();
        assertFalse(response.containsHeader("X-One"));
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        response.setLocale(Locale.FRANCE);
        assertEquals(Locale.FRANCE, response.getLocale());
        response.flushBuffer();
    }

    @Test
    void aFullResetClearsTheOutputModeAndTheEncoding() throws IOException {
        // getWriter(), reset(), then getOutputStream() is a valid sequence, and so is the reverse
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.setCharacterEncoding("UTF-16");
        response.setContentType("text/plain");
        response.setLocale(Locale.FRANCE);
        response.getWriter().print("discarded");
        response.reset();
        assertEquals(StandardCharsets.ISO_8859_1.name(), response.getCharacterEncoding());
        assertNull(response.getContentType());
        assertEquals(Locale.getDefault(), response.getLocale());
        ServletOutputStream out = response.getOutputStream();
        out.write("bytes".getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals("bytes".getBytes(StandardCharsets.US_ASCII), (byte[]) response.toHttpResponse().body());

        NettyHttpServletResponse reverse = new NettyHttpServletResponse();
        reverse.getOutputStream().write('x');
        reverse.setCharacterEncoding("UTF-16");
        reverse.reset();
        // the writer uses the encoding the reset response reports, not one from before the reset
        String reported = reverse.getCharacterEncoding();
        PrintWriter writer = reverse.getWriter();
        writer.print("h\u00e9llo");
        assertEquals(reported, reverse.getCharacterEncoding());
        assertArrayEquals("h\u00e9llo".getBytes(Charset.forName(reported)), (byte[]) reverse.toHttpResponse().body());
    }

    @Test
    void aCommittedResponseIgnoresChangesToItsStatusHeadersAndCookies() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.setHeader("X-Before", "kept");
        response.sendRedirect("/login", HttpServletResponse.SC_FOUND, true);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setHeader(HttpHeaders.LOCATION, "/elsewhere");
        response.addHeader(HttpHeaders.LOCATION, "/other");
        response.setHeader("X-Before", null);
        response.setIntHeader("X-After", 1);
        response.addDateHeader("X-Date", 0);
        response.setContentType("text/html;charset=UTF-8");
        response.setCharacterEncoding("UTF-16");
        response.setLocale(Locale.FRANCE);
        response.addCookie(new Cookie("late", "value"));

        assertEquals(HttpServletResponse.SC_FOUND, response.getStatus());
        assertNull(response.getContentType());
        assertEquals(StandardCharsets.ISO_8859_1.name(), response.getCharacterEncoding());
        assertEquals(Locale.getDefault(), response.getLocale());
        MutableHttpResponse<?> micronaut = response.toHttpResponse();
        assertEquals(HttpServletResponse.SC_FOUND, micronaut.code());
        assertEquals(List.of("/login"), micronaut.getHeaders().getAll(HttpHeaders.LOCATION));
        assertEquals("kept", micronaut.getHeaders().get("X-Before"));
        assertFalse(micronaut.getHeaders().contains("X-After"));
        assertFalse(micronaut.getHeaders().contains("X-Date"));
        assertFalse(micronaut.getHeaders().contains(HttpHeaders.CONTENT_TYPE));
        assertFalse(micronaut.getHeaders().contains(HttpHeaders.SET_COOKIE));
    }

    @Test
    void theMessageOfAnErrorIsWrittenInTheCharsetTheResponseDeclares() throws IOException {
        NettyHttpServletResponse written = new NettyHttpServletResponse();
        written.getWriter();
        written.sendError(HttpServletResponse.SC_BAD_REQUEST, "caf\u00e9");
        MutableHttpResponse<?> latin = written.toHttpResponse();
        assertEquals("text/plain;charset=ISO-8859-1", latin.getHeaders().get(HttpHeaders.CONTENT_TYPE).replace(" ", ""));
        assertArrayEquals("caf\u00e9".getBytes(StandardCharsets.ISO_8859_1), (byte[]) latin.body());

        NettyHttpServletResponse plain = new NettyHttpServletResponse();
        plain.sendError(HttpServletResponse.SC_BAD_REQUEST, "caf\u00e9");
        MutableHttpResponse<?> utf8 = plain.toHttpResponse();
        assertEquals("text/plain;charset=UTF-8", utf8.getHeaders().get(HttpHeaders.CONTENT_TYPE).replace(" ", ""));
        assertArrayEquals("caf\u00e9".getBytes(StandardCharsets.UTF_8), (byte[]) utf8.body());

        NettyHttpServletResponse unknown = new NettyHttpServletResponse();
        unknown.setCharacterEncoding("no-such-charset");
        unknown.sendError(HttpServletResponse.SC_BAD_REQUEST, "caf\u00e9");
        assertArrayEquals("caf\u00e9".getBytes(StandardCharsets.UTF_8), (byte[]) unknown.toHttpResponse().body());
        assertEquals("text/plain;charset=UTF-8", unknown.getContentType());
    }

    @Test
    void errorsAndRedirectsSetTheStatus() {
        NettyHttpServletResponse error = new NettyHttpServletResponse();
        error.sendError(HttpServletResponse.SC_NOT_FOUND, "missing");
        assertEquals(HttpServletResponse.SC_NOT_FOUND, error.getStatus());

        NettyHttpServletResponse plainError = new NettyHttpServletResponse();
        plainError.sendError(HttpServletResponse.SC_FORBIDDEN);
        assertEquals(HttpServletResponse.SC_FORBIDDEN, plainError.getStatus());

        NettyHttpServletResponse redirect = new NettyHttpServletResponse();
        redirect.sendRedirect("/login", HttpServletResponse.SC_FOUND, true);
        assertEquals(HttpServletResponse.SC_FOUND, redirect.getStatus());
        assertEquals("/login", redirect.getHeader(HttpHeaders.LOCATION));

        assertEquals("/a?b", redirect.encodeURL("/a?b"));
        assertEquals("/a?b", redirect.encodeRedirectURL("/a?b"));
    }

    @Test
    void cookiesBecomeSetCookieHeaders() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        Cookie cookie = new Cookie("name", "value");
        cookie.setPath("/");
        cookie.setDomain("example.com");
        cookie.setMaxAge(60);
        cookie.setSecure(true);
        cookie.setHttpOnly(true);
        cookie.setAttribute("SameSite", "Strict");
        response.addCookie(cookie);
        Cookie plain = new Cookie("plain", null);
        plain.setSecure(true);
        response.addCookie(plain);

        List<String> headers = response.toHttpResponse().getHeaders().getAll(HttpHeaders.SET_COOKIE);
        assertEquals("name=value; Path=/; Domain=example.com; Max-Age=60; Secure; HttpOnly; SameSite=Strict", headers.get(0));
        assertEquals("plain=; Secure", headers.get(1));
    }

    @Test
    void contentTypeIsExposedThroughHeaderAccessors() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        assertFalse(response.containsHeader(HttpHeaders.CONTENT_TYPE));
        assertNull(response.getHeader(HttpHeaders.CONTENT_TYPE));
        assertTrue(response.getHeaders(HttpHeaders.CONTENT_TYPE).isEmpty());

        response.setContentType("text/html; charset=UTF-8");
        assertTrue(response.containsHeader("content-type"));
        assertEquals("text/html;charset=UTF-8", response.getHeader("Content-Type"));
        assertEquals(List.of("text/html;charset=UTF-8"), List.copyOf(response.getHeaders("content-type")));
        assertTrue(response.getHeaderNames().contains(HttpHeaders.CONTENT_TYPE));
    }

    @Test
    void committedResponsesCannotBeReset() {
        NettyHttpServletResponse flushed = new NettyHttpServletResponse();
        assertFalse(flushed.isCommitted());
        flushed.flushBuffer();
        assertTrue(flushed.isCommitted());
        assertThrows(IllegalStateException.class, flushed::resetBuffer);
        assertThrows(IllegalStateException.class, flushed::reset);

        NettyHttpServletResponse errored = new NettyHttpServletResponse();
        errored.sendError(HttpServletResponse.SC_BAD_REQUEST, "bad");
        assertTrue(errored.isCommitted());
        assertThrows(IllegalStateException.class, errored::reset);

        NettyHttpServletResponse redirected = new NettyHttpServletResponse();
        redirected.sendRedirect("/login", HttpServletResponse.SC_FOUND, true);
        assertTrue(redirected.isCommitted());
        assertThrows(IllegalStateException.class, redirected::resetBuffer);
    }

    @Test
    void aFlushOfTheWriterOrTheOutputStreamCommitsTheResponse() throws IOException {
        NettyHttpServletResponse written = new NettyHttpServletResponse();
        written.getWriter().write("flushed");
        assertFalse(written.isCommitted());
        written.getWriter().flush();
        assertTrue(written.isCommitted());
        assertThrows(IllegalStateException.class, written::resetBuffer);
        assertThrows(IllegalStateException.class, written::reset);

        NettyHttpServletResponse streamed = new NettyHttpServletResponse();
        streamed.getOutputStream().write(new byte[] {1, 2, 3});
        assertFalse(streamed.isCommitted());
        streamed.getOutputStream().flush();
        assertTrue(streamed.isCommitted());
        assertThrows(IllegalStateException.class, streamed::resetBuffer);
        assertThrows(IllegalStateException.class, streamed::reset);
    }

    @Test
    void cookiesRejectLineBreaksAndKeepCustomAttributes() {
        NettyHttpServletResponse custom = new NettyHttpServletResponse();
        Cookie partitioned = new Cookie("sid", "abc");
        partitioned.setSecure(true);
        partitioned.setAttribute("SameSite", "None");
        partitioned.setAttribute("Partitioned", "");
        custom.addCookie(partitioned);

        String header = custom.toHttpResponse().getHeaders().get(HttpHeaders.SET_COOKIE);
        assertTrue(header.contains("SameSite=None"), header);
        assertTrue(header.contains("; Partitioned"), header);

        NettyHttpServletResponse badValue = new NettyHttpServletResponse();
        assertThrows(IllegalArgumentException.class, () -> badValue.addCookie(new Cookie("sid", "abc\r\nX-Injected: 1")));

        NettyHttpServletResponse badPath = new NettyHttpServletResponse();
        Cookie withBadPath = new Cookie("sid", "abc");
        withBadPath.setPath("/\nSet-Cookie: evil=1");
        assertThrows(IllegalArgumentException.class, () -> badPath.addCookie(withBadPath));
        assertTrue(badPath.toHttpResponse().getHeaders().getAll(HttpHeaders.SET_COOKIE).isEmpty());
    }

    @Test
    void cookiesAreValidatedAsRfc6265Does() {
        Cookie valid = new Cookie("sid", "\"a1!#$%&'()*+-./:<=>?@[]^_`{|}~\"");
        valid.setPath("/app path");
        valid.setDomain(".example.com");
        valid.setMaxAge(0);
        valid.setSecure(true);
        valid.setHttpOnly(true);
        valid.setAttribute("SameSite", "Lax");
        valid.setAttribute("Partitioned", "");
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        response.addCookie(valid);
        assertEquals("sid=\"a1!#$%&'()*+-./:<=>?@[]^_`{|}~\"; Path=/app path; Domain=.example.com; Max-Age=0; Secure; HttpOnly; Partitioned; SameSite=Lax",
            response.toHttpResponse().getHeaders().get(HttpHeaders.SET_COOKIE));

        for (String value : List.of("a;b", "a b", "a,b", "a\\b", "a\"b", "\"a", "\"a\"b\"", "a\tb", "ä")) {
            assertRejected(new Cookie("sid", value), "cookie value", value);
        }
        for (String path : List.of("/a;b", "/a\tb", "/ä")) {
            Cookie cookie = new Cookie("sid", "abc");
            cookie.setPath(path);
            assertRejected(cookie, "cookie path", path);
        }
        Cookie badDomain = new Cookie("sid", "abc");
        badDomain.setDomain("example.com;b");
        assertRejected(badDomain, "cookie domain", "example.com;b");
        Cookie badAttribute = new Cookie("sid", "abc");
        badAttribute.setAttribute("SameSite", "Lax;b");
        assertRejected(badAttribute, "cookie attribute value", "Lax;b");
        assertRejected(new Cookie("sid", "abc") {
            @Override
            public String getName() {
                return "s;d";
            }
        }, "cookie name", "s;d");
        assertRejected(new Cookie("sid", "abc") {
            @Override
            public Map<String, String> getAttributes() {
                return Map.of("Same Site", "Lax");
            }
        }, "cookie attribute name", "Same Site");
    }

    @Test
    void cookiesChangedAfterTheyWereAddedAreValidatedWhenSent() {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        Cookie cookie = new Cookie("sid", "abc");
        response.addCookie(cookie);
        cookie.setValue("a;b");
        assertThrows(IllegalArgumentException.class, response::toHttpResponse);
    }

    private static void assertRejected(Cookie cookie, String part, String rejected) {
        NettyHttpServletResponse response = new NettyHttpServletResponse();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> response.addCookie(cookie));
        assertTrue(e.getMessage().contains(part), e.getMessage());
        assertFalse(e.getMessage().contains(rejected), e.getMessage());
    }
}
