package io.micronaut.vaadin.processor;

import io.micronaut.annotation.processing.test.JavaParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bean definitions the processor creates for the Vaadin types of an application.
 */
class VaadinProcessorTest {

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
            source("example.scope.Custom", """
                package example.scope;

                @jakarta.inject.Scope
                @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
                public @interface Custom {
                }
                """),
            source("example.scope.Main", """
                package example.scope;

                @jakarta.inject.Qualifier
                @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
                public @interface Main {
                }
                """),
            source("example.MainLayout", "package example;\n" + code.formatted(type))).size());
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

    private static boolean hasBeanDefinition(String className, String source) {
        return hasBeanDefinition(className, source(className, source));
    }

    private static boolean hasBeanDefinition(String className, JavaFileObject... sources) {
        return !beanDefinitions(className, sources).isEmpty();
    }

    private static List<String> beanDefinitions(String className, JavaFileObject... sources) {
        String simpleName = className.substring(className.lastIndexOf('.') + 1);
        List<String> generated = new ArrayList<>();
        try (JavaParser parser = new JavaParser()) {
            for (JavaFileObject file : parser.generate(sources)) {
                generated.add(file.getName());
            }
        }
        // $HelloView$Definition, or $NotFound$NotFound0$Definition for a bean the processor associates with a class
        return generated.stream()
            .filter(name -> name.contains("/$" + simpleName + "$") && name.endsWith("$Definition.class"))
            .toList();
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
