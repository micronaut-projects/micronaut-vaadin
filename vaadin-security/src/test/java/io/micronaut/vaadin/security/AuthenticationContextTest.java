package io.micronaut.vaadin.security;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinContext;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.VaadinServletService;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinSessionState;
import io.micronaut.security.authentication.Authentication;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The user of the current Vaadin request.
 */
class AuthenticationContextTest {

    private final VaadinSecurityConfiguration configuration = new VaadinSecurityConfiguration();
    private final AuthenticationContext context = new AuthenticationContext(configuration);
    // CurrentInstance holds its instances weakly: keep them reachable for the length of a test
    private final List<Object> current = new ArrayList<>();

    @AfterEach
    void clear() {
        CurrentInstance.clearAll();
    }

    @Test
    void withoutARequestNobodyIsSignedIn() {
        assertSignedOut();
    }

    @Test
    void aUserTheContainerAuthenticatedIsSignedIn() {
        // no Authentication of Micronaut Security: the principal and the roles of the container
        currentRequest(() -> "someone", Set.of("USER"), "");
        assertTrue(context.isAuthenticated());
        assertEquals(Optional.of("someone"), context.getName());
        assertTrue(context.hasRole("USER"));
        assertFalse(context.hasRole("ADMIN"));
        assertEquals(Optional.empty(), context.getAuthentication());
    }

    @Test
    void theAuthenticationOfTheRequest() {
        // the roles of the Authentication, not those of the container
        currentRequest(Authentication.build("user", List.of("ADMIN"), Map.of()), Set.of("OTHER"), "");
        assertTrue(context.isAuthenticated());
        assertEquals(Optional.of("user"), context.getName());
        assertTrue(context.hasRole("ADMIN"));
        assertFalse(context.hasRole("OTHER"));
    }

    @Test
    void loggingOutPostsToTheLogoutPath() {
        assertEquals(VaadinSecurityConfiguration.DEFAULT_LOGOUT_PATH, configuration.getLogoutPath());
        configuration.setLogoutPath("/sign-out");
        currentRequest(null, Set.of(), "");
        List<Object> invocations = recordJavaScript();

        context.logout();

        assertEquals(2, invocations.size());
        assertTrue(invocations.get(0).toString().contains("form.method = 'POST'"), invocations::toString);
        assertEquals("/sign-out", invocations.get(1));
    }

    @Test
    void loggingOutPostsBelowTheContextPath() {
        currentRequest(null, Set.of(), "/app");
        List<Object> invocations = recordJavaScript();

        context.logout();

        assertEquals("/app" + VaadinSecurityConfiguration.DEFAULT_LOGOUT_PATH, invocations.get(1));
    }

    @Test
    void loggingOutWithoutARequestPostsBelowTheContextPathOfTheSession() {
        // a background UI.access callback: the UI is current, the request is not
        VaadinSession session = session(servletContext("/app"));
        List<Object> invocations = recordJavaScript(session);

        context.logout();

        assertEquals("/app" + VaadinSecurityConfiguration.DEFAULT_LOGOUT_PATH, invocations.get(1));
        assertEquals(VaadinSessionState.CLOSING, session.getState());
    }

    @Test
    void theLogoutUrl() {
        assertEquals("/logout", AuthenticationContext.logoutUrl(null, "/logout"));
        assertEquals("/app/logout", AuthenticationContext.logoutUrl("/app", "/logout"));
        // an absolute URL is left as it is
        assertEquals("https://sso.example.com/logout", AuthenticationContext.logoutUrl("/app", "https://sso.example.com/logout"));
    }

    private List<Object> recordJavaScript() {
        return recordJavaScript((VaadinSession) null);
    }

    private List<Object> recordJavaScript(@Nullable VaadinSession session) {
        List<Object> invocations = new ArrayList<>();
        UI ui = new UI() {
            private final Page page = new Page(this) {
                @Override
                public PendingJavaScriptResult executeJs(String expression, Object... parameters) {
                    invocations.add(expression);
                    invocations.addAll(List.of(parameters));
                    return null;
                }
            };

            @Override
            public Page getPage() {
                return page;
            }

            @Override
            public VaadinSession getSession() {
                return session;
            }
        };
        current.add(ui);
        UI.setCurrent(ui);
        return invocations;
    }

    private VaadinSession session(ServletContext servletContext) {
        VaadinServletService service = new VaadinServletService() {
            private final VaadinContext context = new VaadinServletContext(servletContext);

            @Override
            public VaadinContext getContext() {
                return context;
            }
        };
        VaadinSession session = new VaadinSession(service) {
            @Override
            public boolean hasLock() {
                return true;
            }
        };
        current.add(service);
        current.add(session);
        return session;
    }

    private static ServletContext servletContext(String contextPath) {
        return (ServletContext) Proxy.newProxyInstance(ServletContext.class.getClassLoader(),
            new Class<?>[] {ServletContext.class},
            (proxy, method, args) -> "getContextPath".equals(method.getName()) ? contextPath : null);
    }

    private void assertSignedOut() {
        assertFalse(context.isAuthenticated());
        assertEquals(Optional.empty(), context.getName());
        assertFalse(context.hasRole("ADMIN"));
    }

    private void currentRequest(Principal principal, Set<String> roles, String contextPath) {
        VaadinRequest request = request(principal, roles, contextPath);
        current.add(request);
        CurrentInstance.set(VaadinRequest.class, request);
    }

    private static VaadinRequest request(Principal principal, Set<String> roles, String contextPath) {
        return (VaadinRequest) Proxy.newProxyInstance(VaadinRequest.class.getClassLoader(),
            new Class<?>[] {VaadinRequest.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getUserPrincipal" -> principal;
                case "isUserInRole" -> roles.contains((String) args[0]);
                case "getContextPath" -> contextPath;
                default -> null;
            });
    }
}
