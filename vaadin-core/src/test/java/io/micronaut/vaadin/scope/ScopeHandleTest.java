package io.micronaut.vaadin.scope;

import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServlet;
import io.micronaut.context.ApplicationContext;
import io.micronaut.inject.BeanIdentifier;
import io.micronaut.vaadin.MicronautVaadinServletService;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The handle through which the listeners of a session refer to a scope, read back from a serialized session.
 */
class ScopeHandleTest {

    private final ApplicationContext context = ApplicationContext.builder().start();

    @AfterEach
    void close() {
        VaadinService.setCurrent(null);
        context.close();
    }

    @Test
    void aRestoredHandleDestroysTheBeansCreatedAfterTheRestorationWithTheCurrentScope() throws Exception {
        AbstractVaadinScope.ScopeHandle restored = RouteBeanStoreTest.roundTrip(context.getBean(VaadinUIScope.class).handle());
        VaadinUIScope.UIBeanStore store = new VaadinUIScope.UIBeanStore();
        RouteBeanStoreTest.Bean bean = new RouteBeanStoreTest.Bean(BeanIdentifier.of("created after the restoration"));
        store.beans().put(bean.id(), bean);

        VaadinService.setCurrent(service());
        restored.destroy(store);

        assertEquals(1, bean.closed);
    }

    private MicronautVaadinServletService service() {
        ServletContext servletContext = proxy(ServletContext.class);
        VaadinServlet servlet = new VaadinServlet() {
            @Override
            public ServletContext getServletContext() {
                return servletContext;
            }
        };
        return new MicronautVaadinServletService(servlet, proxy(DeploymentConfiguration.class), context);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> returned = method.getReturnType();
            if (returned == boolean.class) {
                return false;
            }
            if (returned == int.class) {
                return 0;
            }
            return returned == long.class ? (Object) 0L : null;
        });
    }
}
