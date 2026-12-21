package io.micronaut.vaadin.processor;

import io.micronaut.inject.writer.GeneratedFile;
import org.junit.jupiter.api.Test;

import javax.annotation.processing.FilerException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VaadinTypeVisitorTest {

    @Test
    void anEntryNamesItsType() {
        StringWriter content = new StringWriter();
        VaadinTypeVisitor.writeEntry(file(() -> content), "example.HelloView");
        assertEquals("example.HelloView", content.toString());
    }

    @Test
    void anEntryWrittenOnAnEarlierVisitOfTheClassIsKept() {
        // the Python compiler visits a class more than once: the filer refuses to open its entry again
        GeneratedFile written = file(() -> {
            throw new FilerException("Attempt to reopen a file for path META-INF/micronaut-vaadin/development-types/example.HelloView");
        });
        assertDoesNotThrow(() -> VaadinTypeVisitor.writeEntry(written, "example.HelloView"));
    }

    @Test
    void anEntryThatCannotBeWrittenFailsTheCompilation() {
        IOException failure = new IOException("disk full");
        GeneratedFile broken = file(() -> {
            throw failure;
        });
        UncheckedIOException e = assertThrows(UncheckedIOException.class, () -> VaadinTypeVisitor.writeEntry(broken, "example.HelloView"));
        assertSame(failure, e.getCause());
    }

    private interface WriterSupplier {
        Writer open() throws IOException;
    }

    private static GeneratedFile file(WriterSupplier writer) {
        return new GeneratedFile() {
            @Override
            public URI toURI() {
                return URI.create("file:///META-INF/micronaut-vaadin/development-types/example.HelloView");
            }

            @Override
            public String getName() {
                return "META-INF/micronaut-vaadin/development-types/example.HelloView";
            }

            @Override
            public InputStream openInputStream() {
                throw new UnsupportedOperationException();
            }

            @Override
            public OutputStream openOutputStream() {
                throw new UnsupportedOperationException();
            }

            @Override
            public Reader openReader() {
                throw new UnsupportedOperationException();
            }

            @Override
            public CharSequence getTextContent() {
                throw new UnsupportedOperationException();
            }

            @Override
            public Writer openWriter() throws IOException {
                return writer.open();
            }
        };
    }
}
