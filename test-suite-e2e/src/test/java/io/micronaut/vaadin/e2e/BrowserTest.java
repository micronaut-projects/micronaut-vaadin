package io.micronaut.vaadin.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.FilePayload;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin in a real browser: the client loads, talks to the server, and receives pushed updates.
 */
@MicronautTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BrowserTest {

    @Inject
    EmbeddedServer server;

    private static final String ATMOSPHERE_TRANSPORT = "X-Atmosphere-Transport";

    private Playwright playwright;
    private Browser browser;
    private Page page;

    @BeforeAll
    void startBrowser() {
        // the first page of development mode builds its frontend: a busy build machine can take longer than the
        // default of 5 seconds
        PlaywrightAssertions.setDefaultAssertionTimeout(30_000);
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    void stopBrowser() {
        // the setup may have failed part way, and the driver of Playwright is closed whatever happens to the browser
        try {
            if (browser != null) {
                browser.close();
            }
        } finally {
            if (playwright != null) {
                playwright.close();
            }
        }
    }

    @BeforeEach
    void openPage() {
        page = browser.newPage();
        // report what went wrong in the browser with the test output
        page.onConsoleMessage(message -> {
            if ("error".equals(message.type())) {
                System.out.println("BROWSER " + message.text());
            }
        });
        page.onResponse(response -> {
            if (response.status() >= 400) {
                System.out.println("BROWSER " + response.status() + " " + response.url());
            }
        });
        page.onRequestFailed(request -> System.out.println("BROWSER failed " + request.url() + " " + request.failure()));
    }

    @AfterEach
    void closePage() {
        page.close();
    }

    private String url(String path) {
        return server.getURI().resolve(path).toString();
    }

    @Test
    void theViewRendersWithItsInjectedService() {
        page.navigate(url("/"));
        assertThat(page.locator("#greeting")).hasText("Hello from Vaadin");
    }

    @Test
    void clicksRoundTripToTheServer() {
        page.navigate(url("/"));
        page.locator("#count-button").click();
        assertThat(page.locator("#count")).hasText("1");
        page.locator("#count-button").click();
        assertThat(page.locator("#count")).hasText("2");
    }

    @Test
    void filesAreUploaded() {
        page.navigate(url("/upload"));
        page.locator("#upload input[type=file]").setInputFiles(
            new FilePayload("hello.txt", "text/plain", "Hello from a file".getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("#result")).hasText("hello.txt: Hello from a file");
    }

    @Test
    void backgroundUpdatesArePushed() {
        page.navigate(url("/push"));
        page.locator("#start").click();
        assertThat(page.locator("#status")).hasText("pushed");
    }

    @Test
    void twoTabsOfOneSessionHaveTheirOwnPushConnections() {
        // one browser context: the tabs share the cookie, and so the HTTP session
        try (BrowserContext context = browser.newContext()) {
            Page first = context.newPage();
            Page second = context.newPage();
            first.navigate(url("/push"));
            second.navigate(url("/push"));
            assertThat(second.locator("#status")).hasText("waiting");

            first.locator("#start").click();
            assertThat(first.locator("#status")).hasText("pushed");
            // closing a tab closes its own push connection, not that of the other tab
            first.close();
            second.locator("#start").click();
            assertThat(second.locator("#status")).hasText("pushed");
        }
    }

    @Test
    void backgroundUpdatesArePushedOverLongPollingWithoutWebSockets() {
        // without WebSocket in the browser, Atmosphere falls back to long polling
        page.addInitScript("delete window.WebSocket");
        List<String> transports = new CopyOnWriteArrayList<>();
        page.onRequest(request -> {
            String transport = queryParameter(request.url(), ATMOSPHERE_TRANSPORT);
            if (transport != null) {
                transports.add(transport);
            }
        });
        List<String> sockets = new CopyOnWriteArrayList<>();
        page.onWebSocket(socket -> {
            if (socket.url().contains("/VAADIN/push")) {
                sockets.add(socket.url());
            }
        });
        // click once a poll waits for updates, past Atmosphere's handshake: an update pushed during the
        // handshake is a race between Vaadin and Atmosphere's client, whatever the server
        page.waitForRequest(request -> "long-polling".equals(queryParameter(request.url(), ATMOSPHERE_TRANSPORT))
                && !"0".equals(queryParameter(request.url(), "X-Atmosphere-tracking-id")),
            () -> page.navigate(url("/push")));
        page.locator("#start").click();
        assertThat(page.locator("#status")).hasText("pushed");
        assertFalse(transports.contains("websocket"), "transports: " + transports);
        assertTrue(sockets.isEmpty(), "WebSockets: " + sockets);
    }

    @Test
    void routeScopedBeansSurviveAReloadOfTheirWindow() {
        page.navigate(url("/wizard"));
        String draft = page.locator("#draft").textContent();
        page.reload();
        assertThat(page.locator("#draft")).hasText(draft);
        // leaving the route ends the scope of its beans
        page.navigate(url("/"));
        assertThat(page.locator("#greeting")).hasText("Hello from Vaadin");
        page.navigate(url("/wizard"));
        assertThat(page.locator("#draft")).not().hasText(draft);
    }

    private static @Nullable String queryParameter(String url, String name) {
        Matcher matcher = Pattern.compile("[?&]" + Pattern.quote(name) + "=([^&]*)").matcher(url);
        return matcher.find() ? matcher.group(1) : null;
    }
}
