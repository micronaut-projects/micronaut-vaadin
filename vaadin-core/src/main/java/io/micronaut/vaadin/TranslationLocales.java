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
package io.micronaut.vaadin;

import io.micronaut.core.annotation.Internal;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The locales of the translations of the application, recorded when a native image is built.
 *
 * <p>Flow finds the locales by listing the files of the {@code vaadin-i18n} folder, which a native image cannot
 * list: the build records them in a resource of the image instead.</p>
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Internal
public final class TranslationLocales {

    /**
     * The resource holding the language tags of the locales, one per line.
     */
    public static final String RESOURCE = "META-INF/micronaut-vaadin/translation-locales";

    private TranslationLocales() {
    }

    /**
     * @param locales The locales
     * @return The content of the resource for the locales
     */
    public static byte[] write(List<Locale> locales) {
        StringBuilder content = new StringBuilder();
        for (Locale locale : locales) {
            content.append(locale.toLanguageTag()).append('\n');
        }
        return content.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param classLoader The class loader
     * @return The recorded locales, if the application was built into a native image with translations
     */
    public static Optional<List<Locale>> read(ClassLoader classLoader) {
        try (InputStream in = classLoader.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                .map(Locale::forLanguageTag)
                .toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
