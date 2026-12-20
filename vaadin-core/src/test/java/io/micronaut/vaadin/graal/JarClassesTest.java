/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.vaadin.graal;

import io.micronaut.vaadin.graal.fixture.PackagedClass;
import org.graalvm.nativeimage.hosted.Feature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JarClassesTest {

    private static final String ENTRY = PackagedClass.class.getName().replace('.', '/') + ".class";
    private static final String PACKAGE = PackagedClass.class.getPackageName();

    @TempDir
    Path tempDir;

    @Test
    void findsAClassPackagedInAJar() throws IOException {
        Path jar = tempDir.resolve("library.jar");
        try (OutputStream file = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(file)) {
            out.putNextEntry(new JarEntry(ENTRY));
            out.write(classBytes());
            out.closeEntry();
        }

        assertEquals(List.of(PackagedClass.class), found(jar));
    }

    @Test
    void findsTheSameClassUnpackedInADirectory() throws IOException {
        Path classes = tempDir.resolve("classes");
        Path file = classes.resolve(ENTRY);
        Files.createDirectories(file.getParent());
        Files.write(file, classBytes());

        assertEquals(List.of(PackagedClass.class), found(classes));
    }

    @Test
    void findsTheClassesOfTheDirectoryOfAnAnchorClass() {
        // the test classes are a directory: the anchor class is found unpacked
        List<Class<?>> found = new ArrayList<>();
        JarClasses.forEach(access(List.of()), PackagedClass.class.getName(), PACKAGE, name -> true, found::add);

        assertEquals(List.of(PackagedClass.class), found);
    }

    private List<Class<?>> found(Path location) {
        List<Class<?>> found = new ArrayList<>();
        JarClasses.forEachOnClassPath(access(List.of(location)), PACKAGE, name -> true, found::add);
        return found;
    }

    private static byte[] classBytes() throws IOException {
        try (InputStream in = PackagedClass.class.getClassLoader().getResourceAsStream(ENTRY)) {
            return in.readAllBytes();
        }
    }

    /**
     * The part of the access of a feature that {@code JarClasses} uses.
     */
    private static Feature.FeatureAccess access(List<Path> classPath) {
        return (Feature.FeatureAccess) Proxy.newProxyInstance(JarClassesTest.class.getClassLoader(),
            new Class<?>[] {Feature.FeatureAccess.class}, (proxy, method, args) -> switch (method.getName()) {
                case "findClassByName" -> {
                    try {
                        yield Class.forName((String) args[0], false, JarClassesTest.class.getClassLoader());
                    } catch (ClassNotFoundException e) {
                        yield null;
                    }
                }
                case "getApplicationClassPath" -> classPath;
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }
}
