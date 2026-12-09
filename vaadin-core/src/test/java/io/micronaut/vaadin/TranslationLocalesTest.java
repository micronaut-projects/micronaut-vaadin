package io.micronaut.vaadin;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TranslationLocalesTest {

    @Test
    void theRecordedLocalesAreReadBack() {
        List<Locale> locales = List.of(Locale.ENGLISH, Locale.forLanguageTag("fi-FI"), Locale.forLanguageTag("zh-Hant-TW"));
        byte[] content = TranslationLocales.write(locales);
        ClassLoader classLoader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                return TranslationLocales.RESOURCE.equals(name) ? new ByteArrayInputStream(content) : null;
            }
        };
        assertEquals(Optional.of(locales), TranslationLocales.read(classLoader));
    }

    @Test
    void noLocalesAreReadWithoutARecord() {
        assertEquals(Optional.empty(), TranslationLocales.read(new ClassLoader(null) { }));
    }
}
