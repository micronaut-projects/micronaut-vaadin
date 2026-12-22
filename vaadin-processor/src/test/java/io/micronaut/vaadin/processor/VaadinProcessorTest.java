package io.micronaut.vaadin.processor;

import io.micronaut.annotation.processing.test.JavaParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bean definitions the processor creates for the Vaadin types of an application.
 */
class VaadinProcessorTest {

    private static final Map<String, String> ANNOTATIONS = Map.of(
        "Custom", """
            package example.scope;

            @jakarta.inject.Scope
            @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
            public @interface Custom {
            }
            """,
        "Main", """
            package example.scope;

            @jakarta.inject.Qualifier
            @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
            public @interface Main {
            }
            """);

    @Test
    void aRouteIsABean() {
        assertTrue(hasBeanDefinition("example.HelloView", """
            package example;

            @com.vaadin.flow.router.Route("hello")
            public class HelloView extends com.vaadin.flow.component.Component {
            }
            """));
    }

    @Test
    void aLayoutIsABean() {
        assertTrue(hasBeanDefinition("example.MainLayout", """
            package example;

            @com.vaadin.flow.router.Layout
            public class MainLayout extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout {
            }
            """));
    }

    @Test
    void anErrorViewWithoutAnnotationIsABean() {
        assertTrue(hasBeanDefinition("example.NotFound", """
            package example;

            public class NotFound extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.HasErrorParameter<com.vaadin.flow.router.NotFoundException> {

                @Override
                public int setErrorParameter(com.vaadin.flow.router.BeforeEnterEvent event,
                                             com.vaadin.flow.router.ErrorParameter<com.vaadin.flow.router.NotFoundException> parameter) {
                    return 404;
                }
            }
            """));
    }

    @Test
    void aRecordShellIsABean() {
        assertTrue(hasBeanDefinition("example.Shell", """
            package example;

            public record Shell() implements com.vaadin.flow.component.page.AppShellConfigurator {
            }
            """));
    }

    @Test
    void aComponentWithAnAnnotationOfTheShellIsABean() {
        // misplaced: the bean puts it in the index, where Vaadin's validation finds it
        assertTrue(hasBeanDefinition("example.Misplaced", """
            package example;

            @com.vaadin.flow.component.page.Viewport("width=device-width")
            public class Misplaced extends com.vaadin.flow.component.Component {
            }
            """));
    }

    @Test
    void anAbstractErrorViewIsNotABean() {
        assertFalse(hasBeanDefinition("example.AbstractNotFound", """
            package example;

            public abstract class AbstractNotFound extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.HasErrorParameter<com.vaadin.flow.router.NotFoundException> {
            }
            """));
    }

    @Test
    void aComponentWithoutAnnotationIsNotABean() {
        assertFalse(hasBeanDefinition("example.Plain", """
            package example;

            public class Plain extends com.vaadin.flow.component.Component {
            }
            """));
    }

    @Test
    void aRouterLayoutWithoutLayoutAnnotationIsABean() {
        assertTrue(hasBeanDefinition("example.CustomLayout", """
            package example;

            public class CustomLayout extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.RouterLayout {
            }
            """));
    }

    @Test
    void anAbstractRouterLayoutIsNotABean() {
        assertFalse(hasBeanDefinition("example.AbstractLayout", """
            package example;

            public abstract class AbstractLayout extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.RouterLayout {
            }
            """));
    }

    @Test
    void aVetoedRouterLayoutIsNotABean() {
        // the Java class of a Python class is vetoed: the Python compiler visits the Python class as a class of its own
        assertFalse(hasBeanDefinition("example.VetoedLayout", """
            package example;

            @io.micronaut.core.annotation.Vetoed
            public class VetoedLayout extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.RouterLayout {
            }
            """));
    }

    @Test
    void aRouterLayoutInAVetoedPackageIsNotABean() {
        assertFalse(hasBeanDefinition("example.vetoed.PackagedLayout",
            source("example.vetoed.package-info", """
                @io.micronaut.core.annotation.Vetoed
                package example.vetoed;
                """),
            source("example.vetoed.PackagedLayout", """
                package example.vetoed;

                public class PackagedLayout extends com.vaadin.flow.component.Component
                    implements com.vaadin.flow.router.RouterLayout {
                }
                """)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // a scope, a qualifier, and each kind of injection point make a class a bean without @Bean
        "@jakarta.inject.Singleton public class MainLayout %s { }",
        "@io.micronaut.context.annotation.Bean public class MainLayout %s { }",
        "@jakarta.inject.Named(\"main\") public class MainLayout %s { }",
        "public class MainLayout %s { @jakarta.inject.Inject public MainLayout() { } }",
        "public class MainLayout %s { @jakarta.inject.Inject String title; }",
        "public class MainLayout %s { @jakarta.inject.Inject void setTitle(String title) { } }",
        "public class MainLayout %s { }"
    })
    void aLayoutHasOneBeanDefinition(String code) {
        String type = "extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout";
        assertEquals(1, beanDefinitions("example.MainLayout", source("example.MainLayout", "package example;\n" + code.formatted(type))).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "@example.scope.Custom public class MainLayout %s { }",
        "@example.scope.Main public class MainLayout %s { }",
        // besides annotations that make Micronaut process the class
        "@example.scope.Custom public class MainLayout %s { @jakarta.inject.Inject String title; }",
        "@example.scope.Custom public class MainLayout %s { @jakarta.annotation.PostConstruct void init() { } }",
        "@example.scope.Custom @io.micronaut.context.annotation.Requires(property = \"main\") public class MainLayout %s { }"
    })
    void aLayoutWithAnAnnotationOfAnotherLibraryHasOneBeanDefinition(String code) {
        // javac only gives Micronaut the classes with annotations of its own: not those of another library, whether or not
        // they are scopes or qualifiers
        String type = "extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout";
        assertEquals(1, beanDefinitions("example.MainLayout",
            source("example.scope.Custom", ANNOTATIONS.get("Custom")),
            source("example.scope.Main", ANNOTATIONS.get("Main")),
            source("example.MainLayout", "package example;\n" + code.formatted(type))).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Custom", "Main"})
    void aLayoutHasOneBeanDefinitionInAnIncrementalCompilation(String annotation) {
        // javac then only tells Micronaut of the annotations it supports by name: the other class has one, and makes the
        // processors run
        assertEquals(1, beanDefinitions("example.MainLayout", List.of("-Amicronaut.processing.incremental=true"),
            source("example.scope." + annotation, ANNOTATIONS.get(annotation)),
            source("example.Service", "package example; @jakarta.inject.Singleton public class Service { }"),
            source("example.MainLayout", annotatedLayout("@example.scope." + annotation))).size());
    }

    @Test
    void aLayoutWithAnAnnotationOfAnotherVisitorHasOneBeanDefinition() {
        // Micronaut processes the annotations that a visitor asks for by name
        assertEquals(1, beanDefinitions("example.MainLayout", List.of("-Amicronaut.processing.incremental=true"),
            source(VisitedScopeVisitor.ANNOTATION, """
                package example.visited;

                @jakarta.inject.Scope
                @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
                public @interface VisitedScope {
                }
                """),
            source("example.MainLayout", annotatedLayout("@" + VisitedScopeVisitor.ANNOTATION))).size());
    }

    @Test
    void aLayoutInAnAnnotatedPackageHasOneBeanDefinition(@TempDir Path classes) throws IOException {
        JavaFileObject packageInfo = source("example.package-info",
            "@io.micronaut.context.annotation.Requires(property = \"layouts\")\npackage example;");
        JavaFileObject scope = source("example.scope.Custom", ANNOTATIONS.get("Custom"));
        JavaFileObject layout = source("example.MainLayout", annotatedLayout("@example.scope.Custom"));
        // compiled together, the annotation of the package makes Micronaut process its classes
        assertEquals(1, beanDefinitions("example.MainLayout", packageInfo, scope, layout).size());

        // compiled before, it does not
        try (JavaParser parser = new JavaParser()) {
            for (JavaFileObject file : parser.generate(packageInfo, scope)) {
                if (file.getKind() == JavaFileObject.Kind.CLASS) {
                    Path target = classes.resolve(file.getName().replaceFirst("^/?CLASS_OUTPUT/", ""));
                    Files.createDirectories(target.getParent());
                    try (InputStream in = file.openInputStream()) {
                        Files.copy(in, target);
                    }
                }
            }
        }
        assertTrue(Files.exists(classes.resolve("example/package-info.class")));
        assertEquals(1, beanDefinitions("example.MainLayout",
            List.of("-classpath", classes + File.pathSeparator + System.getProperty("java.class.path")), layout).size());
    }

    @Test
    void anAdvisedNestedLayoutHasTheDefinitionsOfMicronaut() {
        // the bean and its proxy, and none of the visitor
        List<String> definitions = beanDefinitions("example.Layouts$MainLayout", source("example.Layouts", """
            package example;

            public class Layouts {
                @example.Traced
                public static class MainLayout extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout {
                    public void refresh() {
                    }
                }
            }
            """),
            source("example.Traced", """
                package example;

                @io.micronaut.aop.Around
                @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
                public @interface Traced {
                }
                """));
        assertTrue(definitions.stream().noneMatch(name -> name.contains("MainLayout0")), definitions::toString);
        assertFalse(definitions.isEmpty());
    }

    @Test
    void aLayoutThatInheritsWhatIsInjectedHasOneBeanDefinition() {
        assertEquals(1, beanDefinitions("example.MainLayout",
            source("example.BaseLayout", """
                package example;

                public abstract class BaseLayout extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout {
                    @jakarta.inject.Inject
                    protected String title;
                }
                """),
            source("example.MainLayout", """
                package example;

                public class MainLayout extends BaseLayout {
                }
                """)).size());
    }

    @Test
    void aLayoutWithAPrivateConstructorForReflectionHasOneBeanDefinition() {
        assertEquals(1, beanDefinitions("example.Panel", source("example.Panel", """
            package example;

            public class Panel extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout {
                @io.micronaut.core.annotation.ReflectiveAccess
                private Panel() {
                }
            }
            """)).size());
    }

    @Test
    void anInjectedErrorViewHasOneBeanDefinition() {
        assertEquals(1, beanDefinitions("example.NotFound", source("example.NotFound", """
            package example;

            public class NotFound extends com.vaadin.flow.component.Component
                implements com.vaadin.flow.router.HasErrorParameter<com.vaadin.flow.router.NotFoundException> {

                @jakarta.inject.Inject
                public NotFound() {
                }

                @Override
                public int setErrorParameter(com.vaadin.flow.router.BeforeEnterEvent event,
                                             com.vaadin.flow.router.ErrorParameter<com.vaadin.flow.router.NotFoundException> parameter) {
                    return 404;
                }
            }
            """)).size());
    }

    @Test
    void aScopedShellHasOneBeanDefinition() {
        assertEquals(1, beanDefinitions("example.Shell", source("example.Shell", """
            package example;

            @jakarta.inject.Singleton
            @com.vaadin.flow.component.page.Push
            public class Shell implements com.vaadin.flow.component.page.AppShellConfigurator {
            }
            """)).size());
    }

    @Test
    void aLayoutWithoutAccessibleConstructorIsNotABean() {
        // the class compiles: only a view that creates it itself uses it
        assertFalse(hasBeanDefinition("example.Panel", """
            package example;

            public class Panel extends com.vaadin.flow.component.Component implements com.vaadin.flow.router.RouterLayout {
                private Panel() {
                }

                static Panel of() {
                    return new Panel();
                }
            }
            """));
    }

    @Test
    void anInterfaceThatDeclaresJavaScriptIsIndexedForDevelopmentMode() {
        // development mode bundles its functions
        assertTrue(generated(List.of(), source("example.ScrollJs", """
            package example;

            @com.vaadin.flow.js.JsDefinition
            public interface ScrollJs extends com.vaadin.flow.js.JsInvokers {
                @com.vaadin.flow.js.JsExpression("this.scrollTop = $0")
                void scrollTo(int top);
            }
            """)).stream().anyMatch(name -> name.endsWith("META-INF/micronaut-vaadin/development-types/example.ScrollJs")));
    }

    private static boolean hasBeanDefinition(String className, String source) {
        return hasBeanDefinition(className, source(className, source));
    }

    private static boolean hasBeanDefinition(String className, JavaFileObject... sources) {
        return !beanDefinitions(className, sources).isEmpty();
    }

    private static String annotatedLayout(String annotation) {
        return "package example;\n" + annotation + " public class MainLayout extends com.vaadin.flow.component.Component"
            + " implements com.vaadin.flow.router.RouterLayout { }";
    }

    private static List<String> beanDefinitions(String className, JavaFileObject... sources) {
        return beanDefinitions(className, List.of(), sources);
    }

    private static List<String> beanDefinitions(String className, List<String> options, JavaFileObject... sources) {
        String simpleName = className.substring(className.lastIndexOf('.') + 1);
        // $HelloView$Definition, or $NotFound$NotFound0$Definition for a bean the processor associates with a class
        return generated(options, sources).stream()
            .filter(name -> name.contains("/$" + simpleName + "$") && name.endsWith("$Definition.class"))
            .toList();
    }

    private static List<String> generated(List<String> options, JavaFileObject... sources) {
        List<String> generated = new ArrayList<>();
        try (JavaParser parser = new JavaParser() {
            @Override
            protected Set<String> getCompilerOptions() {
                // in order: an option comes before its value
                Set<String> all = new LinkedHashSet<>(super.getCompilerOptions());
                all.addAll(options);
                return all;
            }
        }) {
            for (JavaFileObject file : parser.generate(sources)) {
                generated.add(file.getName());
            }
        }
        return generated;
    }

    private static JavaFileObject source(String className, String code) {
        URI uri = URI.create("string:///" + className.replace('.', '/') + JavaFileObject.Kind.SOURCE.extension);
        return new SimpleJavaFileObject(uri, JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return code;
            }
        };
    }
}
