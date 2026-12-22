package io.micronaut.vaadin.netty;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.MediaType;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.cookie.Cookie;
import io.micronaut.session.Session;
import io.micronaut.session.http.HttpSessionFilter;
import io.micronaut.session.http.CookieHttpSessionStrategy;
import io.micronaut.session.http.HeadersHttpSessionIdStrategy;
import io.micronaut.session.http.HttpSessionConfiguration;
import io.micronaut.session.http.HttpSessionIdResolver;
import io.micronaut.vaadin.MicronautVaadinServlet;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The request of the servlet facade, a view of a request of Micronaut.
 */
class NettyHttpServletRequestTest {

    private final NettyServletContext servletContext = new NettyServletContext(
        getClass().getClassLoader(), new NettyServletRegistration("vaadinServlet", MicronautVaadinServlet.class.getName(), List.of("/ui/*")));
    private final TestSessionStore sessionStore = new TestSessionStore();

    private static final HttpSessionConfiguration SESSION_CONFIGURATION = new HttpSessionConfiguration();
    private static final HttpSessionIdResolver SESSION_COOKIE = new CookieHttpSessionStrategy(SESSION_CONFIGURATION);
    private static final HttpSessionIdResolver SESSION_HEADER = new HeadersHttpSessionIdStrategy(SESSION_CONFIGURATION);

    // the cookie of Micronaut Session holds the identifier encoded
    private static Cookie sessionCookie(String id) {
        return Cookie.of(SESSION_CONFIGURATION.getCookieName(), Base64.getEncoder().encodeToString(id.getBytes(StandardCharsets.UTF_8)));
    }

    private NettyHttpServletRequest request(MutableHttpRequest<?> micronaut, String body) {
        return new NettyHttpServletRequest(micronaut, new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)),
            servletContext, sessionStore, "/ui", "/view");
    }

    @Test
    void theRequestLineAndParameters() {
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view?a=1&a=2&b=3");
        micronaut.getParameters().add("a", List.of("1", "2")).add("b", List.of("3"));
        NettyHttpServletRequest request = request(micronaut, "");
        assertEquals("GET", request.getMethod());
        assertEquals("/ui/view", request.getRequestURI());
        assertEquals("a=1&a=2&b=3", request.getQueryString());
        assertEquals("/ui", request.getServletPath());
        assertEquals("/view", request.getPathInfo());
        assertEquals("", request.getContextPath());
        assertNull(request.getPathTranslated());
        assertTrue(request.getRequestURL().toString().endsWith("/ui/view"));

        assertEquals("1", request.getParameter("a"));
        assertArrayEquals(new String[] {"1", "2"}, request.getParameterValues("a"));
        assertNull(request.getParameterValues("missing"));
        assertNull(request.getParameter("missing"));
        assertEquals(List.of("a", "b"), Collections.list(request.getParameterNames()).stream().sorted().toList());
        assertArrayEquals(new String[] {"3"}, request.getParameterMap().get("b"));
    }

    @Test
    void headersAndCookies() {
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view")
            .header("X-Many", "a")
            .header("X-Int", "42")
            .header("If-Modified-Since", "Thu, 1 Jan 1970 00:00:01 GMT")
            .cookie(Cookie.of("name", "value"));
        micronaut.getHeaders().add("X-Many", "b");
        NettyHttpServletRequest request = request(micronaut, "");

        assertEquals("a", request.getHeader("x-many"));
        assertEquals(List.of("a", "b"), Collections.list(request.getHeaders("X-Many")));
        assertTrue(Collections.list(request.getHeaderNames()).stream().anyMatch("X-Int"::equalsIgnoreCase));
        assertEquals(42, request.getIntHeader("X-Int"));
        assertEquals(-1, request.getIntHeader("X-Missing"));
        assertEquals(1000L, request.getDateHeader("If-Modified-Since"));
        assertEquals(-1L, request.getDateHeader("X-Missing"));

        jakarta.servlet.http.Cookie[] cookies = request.getCookies();
        assertEquals(1, cookies.length);
        assertEquals("name", cookies[0].getName());
        assertEquals("value", cookies[0].getValue());
        assertNull(request(HttpRequest.GET("/ui/view"), "").getCookies());
    }

    @Test
    void aCookieThatTheServletApiRefusesIsLeftOut() {
        NettyHttpServletRequest request = request(HttpRequest.GET("/").cookie(Cookie.of("name", "value")).cookie(Cookie.of("foo[bar]", "refused")), "");
        jakarta.servlet.http.Cookie[] cookies = request.getCookies();
        assertEquals(1, cookies.length);
        assertEquals("name", cookies[0].getName());
        assertNull(request(HttpRequest.GET("/").cookie(Cookie.of("foo[bar]", "refused")), "").getCookies());
    }

    @Test
    void theBodyIsReadOnce() throws IOException {
        NettyHttpServletRequest request = request(HttpRequest.POST("/ui/view", "")
            .contentType(MediaType.of("text/plain; charset=UTF-8"))
            .header("Content-Length", "5"), "héllo");
        assertEquals("UTF-8", request.getCharacterEncoding());
        assertEquals("text/plain;charset=UTF-8", request.getContentType().replace(" ", ""));
        assertEquals(5, request.getContentLength());
        assertEquals(5L, request.getContentLengthLong());

        ServletInputStream in = request.getInputStream();
        assertFalse(in.isFinished());
        assertTrue(in.isReady());
        byte[] bytes = new byte[16];
        int first = in.read();
        int rest = in.read(bytes, 0, bytes.length);
        assertEquals('h', first);
        assertEquals("éllo", new String(bytes, 0, rest, StandardCharsets.UTF_8));
        assertThrows(UnsupportedOperationException.class, () -> in.setReadListener(null));

        NettyHttpServletRequest text = request(HttpRequest.POST("/ui/view", ""), "line");
        text.setCharacterEncoding("UTF-8");
        assertEquals("line", text.getReader().readLine());
    }

    @Test
    void bothLocaleAccessorsFollowTheWeightsOfTheClient() {
        NettyHttpServletRequest request = request(HttpRequest.GET("http://localhost:8080/ui/view").header("Accept-Language", "fr;q=0.2, en"), "");

        assertEquals(Locale.ENGLISH, request.getLocale());
        assertEquals(List.of(Locale.ENGLISH, Locale.FRENCH), Collections.list(request.getLocales()));
    }

    @Test
    void aMalformedLanguageRangeLeavesTheValidOnes() {
        NettyHttpServletRequest request = request(HttpRequest.GET("http://localhost:8080/ui/view").header("Accept-Language", ";, ;;q=1, de"), "");

        assertEquals(Locale.GERMAN, request.getLocale());
        assertEquals(List.of(Locale.GERMAN), Collections.list(request.getLocales()));
    }

    @Test
    void withoutAcceptLanguageTheLocaleIsTheDefaultOfTheServer() {
        NettyHttpServletRequest request = request(HttpRequest.GET("http://localhost:8080/ui/view"), "");

        assertEquals(Locale.getDefault(), request.getLocale());
        assertEquals(List.of(Locale.getDefault()), Collections.list(request.getLocales()));
    }

    @Test
    void attributesAndTheConnection() {
        NettyHttpServletRequest request = request(HttpRequest.GET("http://localhost:8080/ui/view").header("Accept-Language", "fr-FR, en;q=0.8, *;q=0.5"), "");
        request.setAttribute("one", 1);
        assertEquals(1, request.getAttribute("one"));
        assertTrue(Collections.list(request.getAttributeNames()).contains("one"));
        request.setAttribute("one", null);
        assertNull(request.getAttribute("one"));
        request.setAttribute("two", 2);
        request.removeAttribute("two");
        assertNull(request.getAttribute("two"));

        assertEquals(Locale.FRANCE, request.getLocale());
        assertEquals(List.of(Locale.FRANCE, Locale.ENGLISH), Collections.list(request.getLocales()));
        assertEquals("http", request.getScheme());
        assertFalse(request.isSecure());
        assertNotNull(request.getServerName());
        assertNotNull(request.getProtocol());
        assertNotNull(request.getRemoteAddr());
        assertNotNull(request.getRemoteHost());
        assertNotNull(request.getLocalName());
        assertNotNull(request.getLocalAddr());
        request.getServerPort();
        request.getRemotePort();
        request.getLocalPort();
        assertSame(servletContext, request.getServletContext());
        assertEquals(DispatcherType.REQUEST, request.getDispatcherType());
        assertNull(request.getRequestDispatcher("/other"));
        assertNotNull(request.getRequestId());
        assertNotNull(request.getProtocolRequestId());
    }

    @Test
    void anonymousRequestsHaveNoUser() {
        NettyHttpServletRequest request = request(HttpRequest.GET("/ui/view"), "");
        assertNull(request.getAuthType());
        assertNull(request.getUserPrincipal());
        assertNull(request.getRemoteUser());
        assertFalse(request.isUserInRole("ADMIN"));
    }

    @Test
    void theSessionIsCreatedOnDemand() {
        NettyHttpServletRequest request = request(HttpRequest.GET("/ui/view"), "");
        assertNull(request.getSession(false));
        assertNull(request.getRequestedSessionId());
        HttpSession session = request.getSession();
        assertSame(session, request.getSession(false));
        assertNotNull(session.getId());
        assertSame(servletContext, session.getServletContext());
        // the client asked for no session
        assertNull(request.getRequestedSessionId());
        assertFalse(request.isRequestedSessionIdValid());
    }

    @Test
    void theRequestedSessionIsTheOneTheClientSent() {
        Session current = sessionStore.newSession();
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view").cookie(sessionCookie(current.getId()));
        micronaut.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, current);
        NettyHttpServletRequest request = request(micronaut, "");
        request.setSessionIdResolvers(List.of(SESSION_COOKIE));
        assertEquals(current.getId(), request.getRequestedSessionId());
        assertTrue(request.isRequestedSessionIdValid());
        assertTrue(request.isRequestedSessionIdFromCookie());
    }

    @Test
    void aSessionInAHeaderIsNotFromACookie() {
        Session current = sessionStore.newSession();
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view").header(SESSION_CONFIGURATION.getHeaderNames()[0], current.getId());
        micronaut.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, current);
        NettyHttpServletRequest request = request(micronaut, "");
        request.setSessionIdResolvers(List.of(SESSION_COOKIE, SESSION_HEADER));
        assertEquals(current.getId(), request.getRequestedSessionId());
        assertTrue(request.isRequestedSessionIdValid());
        assertFalse(request.isRequestedSessionIdFromCookie());
    }

    @Test
    void anExpiredSessionIsStillTheRequestedOne() {
        NettyHttpServletRequest request = request(HttpRequest.GET("/ui/view").cookie(sessionCookie("expired")), "");
        request.setSessionIdResolvers(List.of(SESSION_COOKIE));
        assertEquals("expired", request.getRequestedSessionId());
        assertFalse(request.isRequestedSessionIdValid());
        assertTrue(request.isRequestedSessionIdFromCookie());
        HttpSession session = request.getSession();
        assertNotEquals("expired", session.getId());
        assertFalse(request.isRequestedSessionIdValid());
    }

    @Test
    void theRolesOfTheUserComeFromTheBeansThatKnowThem() {
        MutableHttpRequest<?> admin = HttpRequest.GET("/ui/view");
        admin.setUserPrincipal(() -> "admin");
        NettyHttpServletRequest request = request(admin, "");
        request.setUserRoles(List.of((micronaut, role) -> "ADMIN".equals(role) && micronaut.getUserPrincipal().isPresent()));
        assertTrue(request.isUserInRole("ADMIN"));
        assertFalse(request.isUserInRole("OTHER"));

        NettyHttpServletRequest anonymous = request(HttpRequest.GET("/ui/view"), "");
        anonymous.setUserRoles(List.of((micronaut, role) -> true));
        assertFalse(anonymous.isUserInRole("ADMIN"));
    }

    @Test
    void theFieldsOfAnUrlEncodedFormAreParameters() {
        MutableHttpRequest<?> micronaut = HttpRequest.POST("/ui/view?name=query", "")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED_TYPE);
        micronaut.getParameters().add("name", List.of("query"));
        NettyHttpServletRequest request = request(micronaut, "name=v%C3%A4lue&name=other&empty=&flag");
        assertEquals("query", request.getParameter("name"));
        assertArrayEquals(new String[] {"query", "välue", "other"}, request.getParameterValues("name"));
        assertEquals("", request.getParameter("empty"));
        assertEquals("", request.getParameter("flag"));
        assertEquals(List.of("name", "empty", "flag"), Collections.list(request.getParameterNames()));
    }

    @Test
    void theFormOfAPutStaysForItsHandler() throws IOException {
        MutableHttpRequest<?> micronaut = HttpRequest.PUT("/ui/view?name=query", "").contentType(MediaType.APPLICATION_FORM_URLENCODED_TYPE);
        micronaut.getParameters().add("name", List.of("query"));
        NettyHttpServletRequest request = request(micronaut, "name=value");
        assertArrayEquals(new String[] {"query"}, request.getParameterValues("name"));
        assertEquals("name=value", new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void aFormTheServletReadsItselfIsNotParameters() throws IOException {
        MutableHttpRequest<?> micronaut = HttpRequest.POST("/ui/view", "").contentType(MediaType.APPLICATION_FORM_URLENCODED_TYPE);
        NettyHttpServletRequest request = request(micronaut, "name=value");
        assertEquals("name=value", new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        assertNull(request.getParameter("name"));
    }

    @Test
    void thePartsOfAMultipartRequest() throws Exception {
        NettyHttpServletRequest request = request(HttpRequest.POST("/ui/view", ""), "");
        assertThrows(ServletException.class, request::getParts);

        NettyPart file = new NettyPart("file", "hello.txt", "text/plain", Path.of("hello.part"));
        request.setParts(List.of(file));
        assertEquals(List.of(file), List.copyOf(request.getParts()));
        assertSame(file, request.getPart("file"));
        assertNull(request.getPart("missing"));
    }

    @Test
    void theFieldsOfAFormAreParameters(@TempDir Path directory) throws Exception {
        MutableHttpRequest<?> micronaut = HttpRequest.POST("/ui/view?name=query&page=1", "");
        micronaut.getParameters().add("name", List.of("query")).add("page", List.of("1"));
        NettyHttpServletRequest request = request(micronaut, "");
        request.setParts(List.of(
            new NettyPart("file", "hello.txt", "text/plain", Files.writeString(directory.resolve("file.part"), "Hello")),
            new NettyPart("name", null, null, Files.writeString(directory.resolve("name.part"), "välue", StandardCharsets.UTF_8)),
            new NettyPart("name", null, "text/plain; charset=ISO-8859-1", Files.write(directory.resolve("other.part"), "öther".getBytes(StandardCharsets.ISO_8859_1)))));

        assertEquals("query", request.getParameter("name"));
        assertArrayEquals(new String[] {"query", "välue", "öther"}, request.getParameterValues("name"));
        assertNull(request.getParameter("file"));
        assertEquals(List.of("name", "page"), Collections.list(request.getParameterNames()));
        assertArrayEquals(new String[] {"1"}, request.getParameterMap().get("page"));
    }

    @Test
    void changingTheSessionIdRotatesTheIdAndKeepsBoundAttributes() {
        NettyHttpServletRequest withoutSession = request(HttpRequest.GET("/ui/view"), "");
        assertThrows(IllegalStateException.class, withoutSession::changeSessionId);

        // a session that was saved in the store: rotation must delete it there
        Session saved = sessionStore.save(sessionStore.newSession()).join();
        String originalId = saved.getId();
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view");
        micronaut.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, saved);
        NettyHttpServletRequest request = request(micronaut, "");
        HttpSession httpSession = request.getSession();
        assertEquals(originalId, httpSession.getId());
        List<String> events = new java.util.ArrayList<>();
        httpSession.setAttribute("bound", new HttpSessionBindingListener() {
            @Override
            public void valueBound(HttpSessionBindingEvent event) {
                events.add("bound");
            }

            @Override
            public void valueUnbound(HttpSessionBindingEvent event) {
                events.add("unbound");
            }
        });
        httpSession.setAttribute("plain", "value");
        assertTrue(sessionStore.sessions.containsKey(originalId));

        String rotatedId = request.changeSessionId();

        assertNotEquals(originalId, rotatedId);
        assertEquals(rotatedId, httpSession.getId());
        assertEquals("value", httpSession.getAttribute("plain"));
        assertEquals(rotatedId, request.getSession(false).getId());
        assertFalse(sessionStore.sessions.containsKey(originalId));
        // migrating to a new id must not unbind attributes kept in the rotated session
        assertEquals(List.of("bound"), events);
    }

    @Test
    void changingTheSessionIdKeepsTheSessionWhenTheStoreCannotDeleteIt() {
        Session saved = sessionStore.save(sessionStore.newSession()).join();
        String originalId = saved.getId();
        MutableHttpRequest<?> micronaut = HttpRequest.GET("/ui/view");
        micronaut.setAttribute(HttpSessionFilter.SESSION_ATTRIBUTE, saved);
        NettyHttpServletRequest request = request(micronaut, "");
        HttpSession httpSession = request.getSession();
        List<String> events = new java.util.ArrayList<>();
        httpSession.setAttribute("bound", new HttpSessionBindingListener() {
            @Override
            public void valueUnbound(HttpSessionBindingEvent event) {
                events.add("unbound");
            }
        });
        sessionStore.failDeletes = true;

        assertThrows(IllegalStateException.class, request::changeSessionId);

        assertEquals(originalId, httpSession.getId());
        assertEquals(originalId, request.getSession(false).getId());
        assertSame(saved, micronaut.getAttribute(HttpSessionFilter.SESSION_ATTRIBUTE).orElseThrow());
        assertTrue(sessionStore.sessions.containsKey(originalId));
        // the kept session still unbinds its attributes when the store destroys it
        NettyHttpSession.destroyed(saved, sessionStore, servletContext);
        assertEquals(List.of("unbound"), events);
    }
}
