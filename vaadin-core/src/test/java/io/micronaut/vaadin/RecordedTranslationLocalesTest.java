package io.micronaut.vaadin;

import com.vaadin.flow.i18n.DefaultI18NProvider;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.server.VaadinServletService;
import io.micronaut.context.ApplicationContext;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A native image cannot list the translation files, so the instantiator provides the locales recorded when the image
 * was built.
 */
class RecordedTranslationLocalesTest {

    @Test
    void theRecordedLocalesAreProvidedWhenTheApplicationHasNoProvider() {
        List<Locale> locales = List.of(Locale.ENGLISH, Locale.forLanguageTag("fi-FI"));
        byte[] record = TranslationLocales.write(locales);
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            public InputStream getResourceAsStream(String name) {
                return TranslationLocales.RESOURCE.equals(name) ? new ByteArrayInputStream(record) : super.getResourceAsStream(name);
            }
        };
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try (ApplicationContext context = ApplicationContext.run()) {
            MicronautInstantiator instantiator = new MicronautInstantiator(new VaadinServletService() {
            }, context);
            I18NProvider provider = instantiator.getI18NProvider();
            assertInstanceOf(DefaultI18NProvider.class, provider);
            assertEquals(locales, provider.getProvidedLocales());
            assertSame(provider, instantiator.getI18NProvider());
        } finally {
            thread.setContextClassLoader(previous);
        }
    }
}
