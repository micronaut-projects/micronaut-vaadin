package io.micronaut.vaadin.netty;

import io.micronaut.context.ApplicationContext;
import io.netty.channel.DefaultEventLoopGroup;
import io.netty.channel.EventLoopGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VaadinExecutorTest {

    @Test
    void customNamedExecutorIsResolved() {
        Executor custom = Runnable::run;
        try (ApplicationContext context = ApplicationContext.builder().build()) {
            context.registerSingleton(Executor.class, custom, io.micronaut.inject.qualifiers.Qualifiers.byName("custom-vaadin"));
            context.start();

            Executor resolved = VaadinNettyRuntime.resolveExecutor(context, "custom-vaadin");
            assertSame(custom, resolved);
        }
    }

    @Test
    void configuredExecutorReachesRuntime(@TempDir Path projectDir) {
        Executor custom = Runnable::run;
        try (ApplicationContext context = ApplicationContext.builder(Map.of(
            "vaadin.executor", "custom-vaadin",
            "vaadin.project.basedir", projectDir.toString(),
            "vaadin.production-mode", "true"
        )).build()) {
            context.registerSingleton(Executor.class, custom, io.micronaut.inject.qualifiers.Qualifiers.byName("custom-vaadin"));
            context.start();

            VaadinNettyRuntime runtime = context.getBean(VaadinNettyRuntime.class);
            assertSame(custom, runtime.executor());
        }
    }

    @Test
    void eventLoopGroupExecutorIsRejected() {
        EventLoopGroup eventLoop = new DefaultEventLoopGroup(1);
        try (ApplicationContext context = ApplicationContext.builder().build()) {
            context.registerSingleton(Executor.class, eventLoop, io.micronaut.inject.qualifiers.Qualifiers.byName("event-loop"));
            context.start();

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> VaadinNettyRuntime.resolveExecutor(context, "event-loop"));
            assertTrue(e.getMessage().contains("EventLoopGroup"), e.getMessage());
        } finally {
            eventLoop.shutdownGracefully();
        }
    }
}
