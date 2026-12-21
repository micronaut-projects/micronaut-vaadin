package io.micronaut.vaadin.servlet;

import io.micronaut.http.server.HttpServerConfiguration;
import jakarta.servlet.MultipartConfigElement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The multipart limits of the Vaadin servlet follow Micronaut's HTTP server configuration.
 */
class MultipartConfigTest {

    @Test
    void defaultsAreBounded() {
        HttpServerConfiguration serverConfiguration = new HttpServerConfiguration();
        MultipartConfigElement element = VaadinServletInitializer.multipartConfig(serverConfiguration);

        assertTrue(element.getMaxFileSize() > 0);
        assertTrue(element.getMaxRequestSize() > 0);
        assertEquals(serverConfiguration.getMultipart().getMaxFileSize(), element.getMaxFileSize());
        assertEquals(serverConfiguration.getMaxRequestSize(), element.getMaxRequestSize());
        assertEquals("", element.getLocation());
    }

    @Test
    void disabledMultipartLeavesTheServletWithoutMultipartConfig() {
        HttpServerConfiguration serverConfiguration = new HttpServerConfiguration();
        serverConfiguration.getMultipart().setEnabled(false);

        assertNull(VaadinServletInitializer.multipartConfig(serverConfiguration));
    }

    @Test
    void explicitlyEnabledMultipartIsConfigured() {
        HttpServerConfiguration serverConfiguration = new HttpServerConfiguration();
        serverConfiguration.getMultipart().setEnabled(true);

        MultipartConfigElement element = VaadinServletInitializer.multipartConfig(serverConfiguration);

        assertEquals(serverConfiguration.getMultipart().getMaxFileSize(), element.getMaxFileSize());
    }

    @Test
    void configuredLimitsAndLocationAreApplied(@TempDir Path uploadDir) {
        HttpServerConfiguration serverConfiguration = new HttpServerConfiguration();
        serverConfiguration.setMaxRequestSize(20_971_520L);
        serverConfiguration.getMultipart().setMaxFileSize(5_242_880L);
        serverConfiguration.getMultipart().setThreshold(65_536L);
        serverConfiguration.getMultipart().setLocation(uploadDir.toFile());

        MultipartConfigElement element = VaadinServletInitializer.multipartConfig(serverConfiguration);

        assertEquals(5_242_880L, element.getMaxFileSize());
        assertEquals(20_971_520L, element.getMaxRequestSize());
        assertEquals(65_536, element.getFileSizeThreshold());
        assertEquals(uploadDir.toFile().getAbsolutePath(), element.getLocation());
    }
}
