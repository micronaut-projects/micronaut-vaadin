package io.micronaut.vaadin.startup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DevelopmentTypeNamesTest {

    private static final String INDEX = "META-INF/micronaut-vaadin/development-types/";

    @Test
    void theIndexIsReadFromDirectoriesAndJarFiles(@TempDir Path temp) throws IOException {
        Path classes = temp.resolve("classes");
        Path index = Files.createDirectories(classes.resolve(INDEX));
        Files.writeString(index.resolve("com.example.app.HelloView"), "com.example.app.HelloView");
        Files.writeString(index.resolve("com.example.app.HelloView$Badge"), "com.example.app.HelloView$Badge");

        // a JAR file without entries for its directories, as some tools write them: found through its manifest
        Path jar = temp.resolve("library.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            entry(out, INDEX + "com.example.lib.Chart");
            // below the index, but not one of its entries
            entry(out, INDEX + "nested/com.example.lib.Other");
            entry(out, "META-INF/micronaut-vaadin/com.example.lib.Elsewhere");
        }

        // a JAR file without a manifest: found through the entry for the directory of the index
        Path other = temp.resolve("other.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(other))) {
            out.putNextEntry(new JarEntry("META-INF/"));
            out.putNextEntry(new JarEntry("META-INF/micronaut-vaadin/"));
            out.putNextEntry(new JarEntry(INDEX));
            entry(out, INDEX + "com.example.other.Map");
        }

        try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL(), jar.toUri().toURL(), other.toUri().toURL()}, null)) {
            assertEquals(
                Set.of("com.example.app.HelloView", "com.example.app.HelloView$Badge", "com.example.lib.Chart", "com.example.other.Map"),
                VaadinTypeIndex.developmentTypeNames(loader));
        }
    }

    @Test
    void noIndexHasNoTypes(@TempDir Path temp) throws IOException {
        try (URLClassLoader loader = new URLClassLoader(new URL[] {temp.toUri().toURL()}, null)) {
            assertEquals(Set.of(), VaadinTypeIndex.developmentTypeNames(loader));
        }
    }

    private static void entry(JarOutputStream out, String name) throws IOException {
        out.putNextEntry(new JarEntry(name));
        out.write(name.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
