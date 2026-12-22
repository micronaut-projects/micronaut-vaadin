package io.micronaut.vaadin.security;

import io.micronaut.http.HttpRequest;
import io.micronaut.security.authentication.Authentication;
import io.micronaut.security.filters.AuthenticationFetcher;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Errors from one authentication fetcher do not abort authentication by subsequent fetchers.
 */
class VaadinAuthenticationFilterTest {

    @Test
    void failingFetcherDoesNotAbortSubsequentFetchers() throws Exception {
        AuthenticationFetcher<HttpRequest<?>> failing = request -> subscriber ->
            subscriber.onError(new IllegalStateException("malformed token"));
        AuthenticationFetcher<HttpRequest<?>> succeeding = request -> subscriber -> {
            subscriber.onSubscribe(new org.reactivestreams.Subscription() {
                @Override
                public void request(long n) {
                    subscriber.onNext(Authentication.build("alice", List.of("USER")));
                    subscriber.onComplete();
                }

                @Override
                public void cancel() {
                }
            });
        };
        VaadinAuthenticationFilter filter = new VaadinAuthenticationFilter(List.of(failing, succeeding), null);
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set((HttpServletRequest) req);

        filter.doFilter(request(), response(), chain);

        assertNotNull(seen.get());
        assertNotNull(seen.get().getUserPrincipal());
        assertEquals("alice", seen.get().getRemoteUser());
    }

    @Test
    void failingOnlyFetcherLeavesRequestUnauthenticated() throws Exception {
        AuthenticationFetcher<HttpRequest<?>> failing = request -> (Publisher<Authentication>) subscriber ->
            subscriber.onError(new IllegalStateException("store unavailable"));
        VaadinAuthenticationFilter filter = new VaadinAuthenticationFilter(List.of(failing), null);
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
        HttpServletRequest original = request();

        filter.doFilter(original, response(), (req, res) -> seen.set((HttpServletRequest) req));

        assertNotNull(seen.get());
        assertNull(seen.get().getUserPrincipal());
    }

    @Test
    void staticVaadinAssetsSkipAuthenticationFetchers() throws Exception {
        AtomicInteger fetcherCalls = new AtomicInteger();
        AuthenticationFetcher<HttpRequest<?>> fetcher = request -> subscriber -> {
            fetcherCalls.incrementAndGet();
            subscriber.onComplete();
        };
        VaadinAuthenticationFilter filter = new VaadinAuthenticationFilter(List.of(fetcher), null);

        for (String[] uriAndContext : List.of(
            new String[] {"/VAADIN/static/foo.js", ""},
            new String[] {"/VAADIN/build/bundle.js", ""},
            new String[] {"/VAADIN/themes/mytheme/styles.css", ""},
            new String[] {"/app/VAADIN/static/foo.js", "/app"}
        )) {
            HttpServletRequest original = request(uriAndContext[0], uriAndContext[1]);
            AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
            filter.doFilter(original, response(), (req, res) -> seen.set((HttpServletRequest) req));
            assertSame(original, seen.get());
        }

        assertEquals(0, fetcherCalls.get());

        for (String uri : List.of("/VAADIN/push", "/dashboard")) {
            filter.doFilter(request(uri, ""), response(), (req, res) -> { });
        }
        assertEquals(2, fetcherCalls.get());
    }

    private static HttpServletRequest request() {
        return request("/admin", "");
    }

    @Test
    void fetchersSeeThePathTheContainerMapped() throws Exception {
        AtomicReference<String> seenUri = new AtomicReference<>();
        AuthenticationFetcher<HttpRequest<?>> fetcher = request -> subscriber -> {
            seenUri.set(request.getUri().toString());
            subscriber.onComplete();
        };
        VaadinAuthenticationFilter filter = new VaadinAuthenticationFilter(List.of(fetcher), null);

        filter.doFilter(request("/app/x/../admin;v=1", "/app", "", "/admin", "q=1"), response(), (req, res) -> { });

        assertEquals("/app/admin?q=1", seenUri.get());
    }

    private static HttpServletRequest request(String uri, String contextPath) {
        return request(uri, contextPath, uri.substring(contextPath.length()), null, null);
    }

    private static HttpServletRequest request(String uri, String contextPath, String servletPath, String pathInfo, String query) {
        return (HttpServletRequest) Proxy.newProxyInstance(
            HttpServletRequest.class.getClassLoader(),
            new Class<?>[] {HttpServletRequest.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getMethod" -> "GET";
                case "getRequestURI" -> uri;
                case "getContextPath" -> contextPath;
                case "getServletPath" -> servletPath;
                case "getPathInfo" -> pathInfo;
                case "getQueryString" -> query;
                case "getHeaderNames" -> Collections.emptyEnumeration();
                case "getHeaders" -> Collections.emptyEnumeration();
                case "isSecure" -> false;
                default -> null;
            }
        );
    }

    private static HttpServletResponse response() {
        return (HttpServletResponse) Proxy.newProxyInstance(
            HttpServletResponse.class.getClassLoader(),
            new Class<?>[] {HttpServletResponse.class},
            (proxy, method, args) -> null
        );
    }
}
