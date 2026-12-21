package io.micronaut.vaadin.netty;

import org.atmosphere.cpr.AtmosphereConfig;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Atmosphere creates the asynchronous support by the name of its class, with a constructor taking its
 * configuration: a native image needs it registered for reflection.
 */
class NativeImageMetadataTest {

    @Test
    void theConstructorThatAtmosphereCallsIsRegistered() throws Exception {
        // the constructor Atmosphere calls by reflection exists
        assertNotNull(NettyAtmosphereSupport.class.getConstructor(AtmosphereConfig.class));
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(
            "META-INF/native-image/io.micronaut.vaadin/micronaut-vaadin-netty/reflect-config.json")) {
            assertNotNull(in, "No reflection metadata");
            String metadata = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(metadata.contains("\"" + NettyAtmosphereSupport.class.getName() + "\""), metadata);
            assertTrue(metadata.contains("\"" + AtmosphereConfig.class.getName() + "\""), metadata);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
