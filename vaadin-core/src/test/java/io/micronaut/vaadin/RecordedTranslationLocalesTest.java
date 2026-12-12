package io.micronaut.vaadin;

import com.vaadin.flow.i18n.DefaultI18NProvider;
import com.vaadin.flow.i18n.I18NProvider;
import com.vaadin.flow.server.VaadinServletService;
import io.micronaut.context.ApplicationContext;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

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
        RecordLoader loader = new RecordLoader(TranslationLocales.write(locales));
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
            assertEquals(1, loader.reads.get());
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    @Test
    void theAbsenceOfARecordIsLookedUpOnce() {
        RecordLoader loader = new RecordLoader(null);
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try (ApplicationContext context = ApplicationContext.run()) {
            MicronautInstantiator instantiator = new MicronautInstantiator(new VaadinServletService() {
            }, context);
            instantiator.getI18NProvider();
            instantiator.getI18NProvider();
            assertEquals(1, loader.reads.get());
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private static final class RecordLoader extends ClassLoader {
        private final byte@Nullable [] record;
        private final AtomicInteger reads = new AtomicInteger();

        RecordLoader(byte@Nullable [] record) {
            super(RecordedTranslationLocalesTest.class.getClassLoader());
            this.record = record;
        }

        @Override
        public @Nullable InputStream getResourceAsStream(String name) {
            if (!TranslationLocales.RESOURCE.equals(name)) {
                return super.getResourceAsStream(name);
            }
            reads.incrementAndGet();
            return record == null ? null : new ByteArrayInputStream(record);
        }
    }
}
