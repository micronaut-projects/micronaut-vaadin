package io.micronaut.vaadin.docs.e2e;

// tag::test[]
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@MicronautTest // <1>
class CounterViewBrowserTest {

    @Inject
    EmbeddedServer server;

    @Test
    void countsTheClicks() {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.navigate(server.getURI().toString()); // <2>
            page.getByText("Count").click();
            assertThat(page.locator("#count")).hasText("1"); // <3>
        }
    }
}
// end::test[]
