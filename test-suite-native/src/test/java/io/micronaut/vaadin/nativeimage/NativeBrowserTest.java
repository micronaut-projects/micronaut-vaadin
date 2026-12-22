package io.micronaut.vaadin.nativeimage;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.FilePayload;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The application as a native executable, in production mode, driven by a browser.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NativeBrowserTest {

    // class-scoped, so that JUnit deletes it after the suite, also when the executable fails to start
    @TempDir
    static Path tempDir;

    private Process application;
    private int port;
    private Playwright playwright;
    private Browser browser;
    private Page page;

    @BeforeAll
    void start() throws Exception {
        Path executable = Path.of(System.getProperty("native.executable"));
        assertTrue(Files.isExecutable(executable), "No native executable at " + executable);
        // the executable binds a random port and writes the one it bound: no other process can take it in between
        Path portFile = tempDir.resolve("port");
        application = new ProcessBuilder(executable.toString(), "-Dmicronaut.server.port=-1", "-Dtest.port-file=" + portFile)
            .inheritIO()
            .start();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
        while (!Files.exists(portFile)) {
            assertTrue(Instant.now().isBefore(deadline), "The native executable did not start");
            // waits a little for the executable, failing if it exits
            assertFalse(application.waitFor(100, TimeUnit.MILLISECONDS), () -> "The native executable exited with " + application.exitValue());
        }
        port = Integer.parseInt(Files.readString(portFile, StandardCharsets.US_ASCII).trim());
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    void stop() {
        // the setup may have failed part way: whatever is closed first, the others are still closed
        try {
            if (browser != null) {
                browser.close();
            }
        } finally {
            try {
                if (playwright != null) {
                    playwright.close();
                }
            } finally {
                if (application != null) {
                    application.destroy();
                }
            }
        }
    }

    @BeforeEach
    void openPage() {
        page = browser.newPage();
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
    }

    @AfterEach
    void closePage() {
        page.close();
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
    }

    @Test
    void backgroundUpdatesArePushed() {
        page.navigate(url("/push"));
        page.locator("#start").click();
        assertThat(page.locator("#status")).hasText("pushed");
    }

    @Test
    void filesAreUploaded() {
        page.navigate(url("/upload"));
        page.locator("#upload input[type=file]").setInputFiles(
            new FilePayload("hello.txt", "text/plain", "Hello from a file".getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("#result")).hasText("hello.txt: Hello from a file");
    }

    @Test
    void javaScriptDeclaredByAnInterfaceRuns() {
        // Vaadin implements the interface with a dynamic proxy, which the image has to know
        page.navigate(url("/script"));
        page.locator("#script-button").click();
        assertThat(page.locator("#script-result")).hasText("SPAN");
        assertThat(page.locator("#script-result")).hasAttribute("title", "described");
    }

    @Test
    void viewsAreTranslatedFromTheTranslationsOfTheApplication() {
        assertTranslation("en-US", "Hello from a translation");
        assertTranslation("fi-FI", "Terveisiä käännöksestä");
    }

    private void assertTranslation(String locale, String translation) {
        try (BrowserContext context = browser.newContext(new Browser.NewContextOptions().setLocale(locale))) {
            Page translated = context.newPage();
            translated.navigate(url("/translation"));
            assertThat(translated.locator("#translation")).hasText(translation);
        }
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
