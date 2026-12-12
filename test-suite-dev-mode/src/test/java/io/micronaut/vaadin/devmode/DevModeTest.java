package io.micronaut.vaadin.devmode;

import com.vaadin.base.devserver.DevBundleBuildingHandler;
import com.vaadin.flow.internal.DevModeHandler;
import com.vaadin.flow.internal.DevModeHandlerManager;
import io.micronaut.context.annotation.Property;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.vaadin.devmode.app.ContextCapture;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Vaadin in development mode: vaadin-dev-server is on the classpath and production mode is off. The
 * application uses only Vaadin's components, so Vaadin serves its pre-built development bundle and needs
 * no Node.js.
 */
@MicronautTest
@Property(name = "vaadin.eager-server-load", value = "true")
class DevModeTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    ContextCapture capture;

    @Test
    void vaadinServesTheViewWithTheDevelopmentBundle() {
        String page = client.toBlocking().retrieve("/");
        assertTrue(page.contains("Hello from Vaadin"), page);
        assertTrue(page.contains("\"flow/dev-bundle\""), "The page does not use the development bundle: " + page);
        assertTrue(page.contains("\"devToolsEnabled\":true"), "The development tools are not enabled: " + page);
    }

    @Test
    void theModuleOfACustomComponentInsideAViewIsImported() throws IOException {
        // no bean, and no view: development mode finds it in the index of the processor. Flow generates the imports
        // asynchronously: wait for the tasks of this run, or the file may be missing or left by an earlier build
        DevModeHandler handler = DevModeHandlerManager.getDevModeHandler(capture.context()).orElseThrow();
        assertInstanceOf(DevBundleBuildingHandler.class, handler);
        ((DevBundleBuildingHandler) handler).waitForDevBundle();
        Path imports = Path.of(System.getProperty("vaadin.project.basedir"), "src/main/frontend/generated/flow/generated-flow-imports.js");
        String generated = Files.readString(imports);
        assertTrue(generated.contains("@vaadin/details/src/vaadin-details.js"), generated);
    }
}
