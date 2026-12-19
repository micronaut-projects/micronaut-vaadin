package io.micronaut.vaadin;

import com.vaadin.browserless.mocks.MockContext;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.internal.FrontendUtils;
import com.vaadin.flow.server.InitParameters;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.startup.ApplicationConfiguration;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.env.Environment;
import io.micronaut.vaadin.startup.VaadinStartup;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The initialization parameters of Vaadin are listed, to read them from the configuration without reflection.
 */
class InitParametersTest {

    @Test
    void theListHasEveryParameterOfVaadin() throws IllegalAccessException {
        Set<String> constants = new HashSet<>();
        constants.add(FrontendUtils.PROJECT_BASEDIR);
        for (Field field : InitParameters.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) && Modifier.isPublic(modifiers) && field.getType() == String.class && !field.isSynthetic()) {
                constants.add((String) field.get(null));
            }
        }
        // a new Vaadin version adds parameters: add them to VaadinInitParameters.NAMES
        assertEquals(constants, Set.copyOf(VaadinInitParameters.NAMES));
    }

    @Test
    void arbitraryParametersPassThroughAndMicronautKeysAreExcluded() {
        try (ApplicationContext context = ApplicationContext.run(Map.of(
            "vaadin.production-mode", "true",
            "vaadin.custom-flag", "true",
            "vaadin.myAddon.feature-enabled", "yes",
            "vaadin.url-mapping", "/ui/*",
            "vaadin.executor", "blocking",
            "vaadin.allowed-packages", List.of("com.example"),
            "vaadin.security.login-view", "/login",
            "vaadin.dev.something", "ignored"
        ))) {
            Map<String, String> parameters = VaadinInitParameters.from(context);
            assertEquals("true", parameters.get(InitParameters.SERVLET_PARAMETER_PRODUCTION_MODE));
            assertEquals("true", parameters.get("customFlag"));
            assertEquals("yes", parameters.get("myAddon.featureEnabled"));
            assertFalse(parameters.containsKey("production-mode"));
            assertFalse(parameters.containsKey("urlMapping"));
            assertFalse(parameters.containsKey("executor"));
            assertFalse(parameters.containsKey("allowedPackages"));
            assertFalse(parameters.containsKey("security.loginView"));
            assertFalse(parameters.containsKey("dev.something"));
        }
    }

    @Test
    void defaultOptimizeBundleDoesNotOverrideExplicitFalse() throws Exception {
        try (ApplicationContext context = ApplicationContext.run()) {
            assertFalse(VaadinInitParameters.from(context).containsKey(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE));

            Environment environment = context.getEnvironment();
            MicronautApplicationConfigurationFactory factory = new MicronautApplicationConfigurationFactory(environment);
            MockContext servletContext = new MockContext();
            context.getBean(VaadinStartup.class).initialize(servletContext);
            VaadinServletContext vaadinContext = new VaadinServletContext(servletContext);

            Map<String, String> explicitFalse = new HashMap<>(Map.of(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, "false"));
            ApplicationConfiguration appConfigFalse = factory.doCreate(vaadinContext, explicitFalse);
            assertFalse(appConfigFalse.getBooleanProperty(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, true));

            ApplicationConfiguration appConfigDefault = factory.doCreate(vaadinContext, new HashMap<>());
            assertTrue(appConfigDefault.getBooleanProperty(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, false));

            MicronautVaadinServlet servlet = new MicronautVaadinServlet(context) {
                @Override
                public ServletContext getServletContext() {
                    return servletContext;
                }
            };
            Properties servletFalse = new Properties();
            servletFalse.setProperty(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, "false");
            DeploymentConfiguration deploymentFalse = servlet.createDeploymentConfiguration(servletFalse);
            assertFalse(deploymentFalse.getBooleanProperty(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, true));

            DeploymentConfiguration deploymentDefault = servlet.createDeploymentConfiguration(new Properties());
            assertTrue(deploymentDefault.getBooleanProperty(InitParameters.SERVLET_PARAMETER_DEVMODE_OPTIMIZE_BUNDLE, false));
        }
    }
}
