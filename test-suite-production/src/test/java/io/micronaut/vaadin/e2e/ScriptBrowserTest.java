package io.micronaut.vaadin.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * JavaScript that an interface of the application declares, which only the production bundle contains.
 */
@MicronautTest
class ScriptBrowserTest {

    @Test
    void javaScriptDeclaredByAnInterfaceRuns(EmbeddedServer server) {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.navigate(server.getURI().resolve("/script").toString());
            page.locator("#script-button").click();
            assertThat(page.locator("#script-result")).hasText("SPAN");
            assertThat(page.locator("#script-result")).hasAttribute("title", "described");
        }
    }
}
