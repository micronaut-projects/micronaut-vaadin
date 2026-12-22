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
package io.micronaut.vaadin.netty;

import com.vaadin.flow.server.VaadinServlet;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Context;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.MediaType;
import io.micronaut.http.body.AsyncRequestBody;
import io.micronaut.http.body.CloseableByteBody;
import io.micronaut.http.form.FormPart;
import io.micronaut.http.server.HttpServerConfiguration;
import io.micronaut.http.server.netty.NettyHttpRequest;
import io.micronaut.inject.qualifiers.Qualifiers;
import io.micronaut.runtime.event.annotation.EventListener;
import io.micronaut.scheduling.ScheduledExecutorTaskScheduler;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.TaskScheduler;
import io.micronaut.session.Session;
import io.micronaut.session.SessionStore;
import io.micronaut.session.event.SessionDestroyedEvent;
import io.micronaut.session.http.HttpSessionIdResolver;
import io.micronaut.vaadin.MicronautVaadinServlet;
import io.micronaut.vaadin.VaadinConfigurationProperties;
import io.micronaut.vaadin.startup.VaadinStartup;
import io.micronaut.websocket.WebSocketSession;
import com.vaadin.flow.server.communication.JSR356WebsocketInitializer;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.EventLoopGroup;
import org.atmosphere.cpr.ApplicationConfig;
import org.atmosphere.cpr.AtmosphereFramework;
import org.atmosphere.cpr.AtmosphereRequest;
import org.atmosphere.cpr.AtmosphereRequestImpl;
import org.atmosphere.cpr.AtmosphereResponse;
import org.atmosphere.cpr.AtmosphereResponseImpl;
import org.atmosphere.cpr.WebSocketProcessorFactory;
import org.atmosphere.websocket.WebSocketProcessor;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Named;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Runs the Vaadin servlet on Netty: starts Vaadin with the types known at compile time, then serves the
 * requests that {@link VaadinNettyRoutes} hands it, on a thread that may block.
 *
 * @author Graeme Rocher
 * @since 1.0.0
 */
@Context
final class VaadinNettyRuntime {

    static final String SERVLET_NAME = "vaadinServlet";
    private static final String UPLOAD_PREFIX = "vaadin-uploads-";
    private static final Logger LOG = LoggerFactory.getLogger(VaadinNettyRuntime.class);

    private final NettyServletContext servletContext;
    private final MicronautVaadinServlet servlet;
    private final SessionStore<Session> sessionStore;
    private final TaskScheduler scheduler;
    private final Executor executor;
    private final VaadinPaths paths;
    private final @Nullable Duration maxAsyncTimeout;
    private final ServletConfig servletConfig;
    private final List<HttpSessionIdResolver> sessionIdResolvers;
    private final List<VaadinUserRoles> userRoles;
    private volatile boolean servletInitialized;
    private final AtmosphereFramework atmosphere;
    // by connection: the attributes of a WebSocket session are those of the HTTP session when Micronaut Session is
    // present, which the push connections of every tab of the browser share
    private final Map<String, AtmosphereWebSocket> webSockets = new ConcurrentHashMap<>();
    // guarded by this
    private @Nullable Path uploadDirectory;

    // the beans the runtime needs, which the container injects
    @SuppressWarnings({"unchecked", "java:S107"})
    VaadinNettyRuntime(ApplicationContext applicationContext,
                       VaadinConfigurationProperties configuration,
                       VaadinStartup startup,
                       @SuppressWarnings("rawtypes") SessionStore sessionStore,
                       @Named(TaskExecutors.SCHEDULED) TaskScheduler scheduler,
                       HttpServerConfiguration serverConfiguration,
                       List<HttpSessionIdResolver> sessionIdResolvers,
                       List<VaadinUserRoles> userRoles) throws ServletException {
        this.sessionStore = sessionStore;
        this.scheduler = scheduler;
        this.executor = resolveExecutor(applicationContext, configuration.getExecutor());
        this.paths = new VaadinPaths(serverConfiguration.getContextPath(), configuration.getUrlMapping());
        this.maxAsyncTimeout = maxAsyncTimeout(serverConfiguration.getIdleTimeout());
        this.sessionIdResolvers = List.copyOf(sessionIdResolvers);
        this.userRoles = List.copyOf(userRoles);

        List<String> mappings = new ArrayList<>();
        mappings.add(configuration.getUrlMapping());
        NettyServletRegistration registration = new NettyServletRegistration(SERVLET_NAME, MicronautVaadinServlet.class.getName(), mappings);
        if (paths.prefix().isEmpty()) {
            registration.setInitParameter(VaadinServlet.INTERNAL_VAADIN_SERVLET_VITE_DEV_MODE_FRONTEND_PATH, "");
        }
        // push: Atmosphere is initialized here with the asynchronous support of Netty, and the Vaadin servlet reuses it
        registration.setInitParameter(ApplicationConfig.PROPERTY_COMET_SUPPORT, NettyAtmosphereSupport.class.getName());
        this.servletContext = new NettyServletContext(applicationContext.getClassLoader(), registration);
        servletContext.setContextPath(paths.contextPath());
        startup.initialize(servletContext);
        JSR356WebsocketInitializer.initAtmosphereForVaadinServlet(registration, servletContext);
        this.atmosphere = (AtmosphereFramework) Objects.requireNonNull(
            servletContext.getAttribute(JSR356WebsocketInitializer.getAttributeName(SERVLET_NAME)), "Atmosphere was not initialized");
        this.servlet = new MicronautVaadinServlet(applicationContext);
        this.servletConfig = registration.toServletConfig(servletContext);
        // as a servlet container does with the load-on-startup of the servlet: otherwise on the first request
        if (configuration.isLoadOnStartup()) {
            initServlet();
        }
    }

    /**
     * Resolves the named executor and ensures it is not a Netty {@link EventLoopGroup}, because Vaadin blocks
     * while holding session locks.
     */
    static Executor resolveExecutor(ApplicationContext applicationContext, String executorName) {
        Executor resolved = applicationContext.getBean(Executor.class, Qualifiers.byName(executorName));
        if (resolved instanceof EventLoopGroup) {
            throw new IllegalArgumentException(
                "vaadin.executor '" + executorName + "' must not be a Netty EventLoopGroup; Vaadin blocks while holding session locks");
        }
        return resolved;
    }

    /**
     * @return The executor used for blocking Vaadin requests and push work
     */
    Executor executor() {
        return executor;
    }

    /**
     * @return The servlet context of Vaadin
     */
    NettyServletContext servletContext() {
        return servletContext;
    }

    /**
     * @return The path under which Vaadin serves its views, empty when Vaadin serves the root
     */
    String getPrefix() {
        return paths.prefix();
    }

    /**
     * Serves a request with the Vaadin servlet. Blocks while Vaadin reads the body and writes the response.
     * When Vaadin makes the request asynchronous, for push over long polling, the response is sent once it
     * completes, without holding the thread.
     *
     * @param request The request
     * @param body    Its body
     * @return The response
     */
    CompletionStage<HttpResponse<?>> service(HttpRequest<?> request, AsyncRequestBody body) {
        VaadinPaths.ServletPath path;
        try {
            path = paths.split(request.getPath());
        } catch (IllegalArgumentException e) {
            LOG.debug("Refused a request of Vaadin: {}", e.getMessage());
            return CompletableFuture.completedFuture(HttpResponse.badRequest());
        }
        if (isMultipart(request)) {
            // uploads: the parts are written to temporary files, which Vaadin reads through getParts(), without holding a
            // thread of the blocking executor, which writes the files; Vaadin then handles the request on that executor
            return readParts(body).thenCompose(parts -> dispatch(executor,
                () -> service(request, path, InputStream.nullInputStream(), parts, () -> deleteParts(parts)), () -> deleteParts(parts)));
        }
        // the body stays open while the request is asynchronous: the servlet may still read it
        CloseableByteBody byteBody = body.takeBody();
        InputStream in = byteBody.toInputStream();
        return service(request, path, in, null, () -> release(in, byteBody));
    }

    /**
     * Serves a request, then releases its body, or its parts, once the response is ready: when the servlet returns,
     * or when the request completes if it is asynchronous.
     */
    private CompletionStage<HttpResponse<?>> service(HttpRequest<?> request, VaadinPaths.ServletPath path, InputStream in, @Nullable List<NettyPart> parts,
                                                     Runnable release) {
        NettyHttpServletRequest servletRequest = newRequest(request, in, path);
        if (parts != null) {
            servletRequest.setParts(parts);
        }
        NettyHttpServletResponse servletResponse = new NettyHttpServletResponse();
        Channel channel = channelOf(request);
        // the event loop of the connection forgets a timeout once it is cancelled. The scheduler of the application keeps
        // it until it expires, and with it the request and its session: one for every update that is pushed
        TaskScheduler timeouts = channel == null ? scheduler : new ScheduledExecutorTaskScheduler(channel.eventLoop());
        servletRequest.setAsyncContextFactory(() -> new NettyAsyncContext(servletRequest, servletResponse, timeouts, executor, maxAsyncTimeout));
        boolean releasedLater = false;
        try {
            serve(servletRequest, servletResponse);
            NettyAsyncContext asyncContext = servletRequest.asyncContext();
            if (asyncContext == null) {
                return CompletableFuture.<HttpResponse<?>>completedFuture(servletResponse.toHttpResponse());
            }
            CompletableFuture<Void> completion = asyncContext.whenComplete();
            if (channel != null) {
                failWhenClosed(channel, asyncContext, completion);
            }
            CompletionStage<HttpResponse<?>> response = completion
                .whenComplete((done, failure) -> release.run())
                .thenApply(done -> servletResponse.toHttpResponse());
            releasedLater = true;
            return response;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ServletException e) {
            throw new IllegalStateException("Vaadin failed to serve " + request.getPath(), e);
        } finally {
            // an asynchronous request releases its body once it completes
            if (!releasedLater) {
                release.run();
            }
        }
    }

    /**
     * @param request A request
     * @return The channel it was received on, if known
     */
    private static @Nullable Channel channelOf(HttpRequest<?> request) {
        NettyHttpRequest<?> nettyRequest = NettyHttpRequest.findBodyRequest(request);
        return nettyRequest == null ? null : nettyRequest.getChannelHandlerContext().channel();
    }

    /**
     * Fails an asynchronous request when its connection closes before it completes. The channel, which serves other
     * requests later, forgets about the request once it completes.
     */
    private static void failWhenClosed(Channel channel, NettyAsyncContext asyncContext, CompletableFuture<Void> completion) {
        ChannelFutureListener listener = closed -> asyncContext.connectionClosed();
        channel.closeFuture().addListener(listener);
        completion.whenComplete((done, failure) -> channel.closeFuture().removeListener(listener));
    }

    /**
     * The longest an asynchronous request waits: less than the server lets a connection idle, which would close the
     * connection under a request that waits for something to push. The client polls again when its poll ends.
     *
     * @param idleTimeout The idle timeout of the server
     * @return The limit, {@code null} when connections may idle forever
     */
    static @Nullable Duration maxAsyncTimeout(@Nullable Duration idleTimeout) {
        if (idleTimeout == null || idleTimeout.isNegative() || idleTimeout.isZero()) {
            return null;
        }
        return idleTimeout.multipliedBy(4).dividedBy(5);
    }

    /**
     * Runs a task on an executor. The task releases what it holds once it runs; if the executor rejects it, the release
     * runs instead, so that nothing is left behind, such as the files of uploaded parts.
     *
     * @param executor The executor
     * @param task     The task, which releases what it holds
     * @param release  The release, for a task that never runs
     * @param <T>      The type of the result
     * @return The result of the task
     */
    static <T> CompletionStage<T> dispatch(Executor executor, Supplier<CompletionStage<T>> task, Runnable release) {
        try {
            // the future of the executor fails with whatever the task throws, an error included: the response never hangs
            return CompletableFuture.supplyAsync(task, executor).thenCompose(Function.identity());
        } catch (RejectedExecutionException e) {
            release.run();
            return CompletableFuture.failedFuture(e);
        }
    }

    private static boolean isMultipart(HttpRequest<?> request) {
        return request.getContentType()
            .map(type -> MediaType.MULTIPART_FORM_DATA_TYPE.getName().equalsIgnoreCase(type.getName()))
            .orElse(false);
    }

    /**
     * The directory of the files of uploaded parts, which only the user running the application may read or write:
     * the temporary directory is shared with the other users of the machine. Created on the first upload.
     */
    private synchronized Path uploadDirectory() throws IOException {
        Path directory = uploadDirectory;
        if (directory == null || !Files.isDirectory(directory)) {
            directory = createPrivateDirectory();
            uploadDirectory = directory;
        }
        return directory;
    }

    private synchronized void deleteUploadDirectory() {
        if (uploadDirectory != null) {
            try {
                Files.deleteIfExists(uploadDirectory);
            } catch (IOException e) {
                LOG.debug("Cannot delete the directory of uploaded parts {}", uploadDirectory, e);
            }
        }
    }

    private static Path createPrivateDirectory() throws IOException {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            return Files.createTempDirectory(UPLOAD_PREFIX, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        }
        // elsewhere, as on Windows, the temporary directory of the JVM is in the profile of the user, whose permissions
        // the directory inherits
        return Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), UPLOAD_PREFIX);
    }

    /**
     * Writes the parts of a form to temporary files.
     *
     * @param body The body of the form
     * @return The parts, once all of them are written; their files are deleted if one of them cannot be read
     */
    private CompletionStage<List<NettyPart>> readParts(AsyncRequestBody body) {
        List<NettyPart> parts = new ArrayList<>();
        CompletionStage<Void> read;
        try {
            read = body.parts().forEach(part -> {
                Path file;
                try {
                    // a new file, which the part creates
                    file = uploadDirectory().resolve(UUID.randomUUID() + ".part");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                String contentType = part.contentType().map(MediaType::toString).orElse(null);
                parts.add(new NettyPart(part.name(), part.fileName(), contentType, file, headersOf(part)));
                return part.transferTo(file);
            });
        } catch (RuntimeException e) {
            deleteParts(parts);
            return CompletableFuture.failedFuture(e);
        }
        return read.handle((done, failure) -> {
            if (failure != null) {
                deleteParts(parts);
                throw failure instanceof CompletionException completion ? completion : new CompletionException(failure);
            }
            return parts;
        });
    }

    private static Map<String, List<String>> headersOf(FormPart part) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        HttpHeaders partHeaders = part.headers();
        for (String name : partHeaders.names()) {
            headers.put(name, partHeaders.getAll(name));
        }
        return headers;
    }

    private static void deleteParts(List<NettyPart> parts) {
        for (NettyPart part : parts) {
            try {
                part.delete();
            } catch (IOException e) {
                LOG.debug("Cannot delete the temporary file of an uploaded part", e);
            }
        }
    }

    /**
     * @param path The path of a WebSocket upgrade
     * @return Whether it is the path of Vaadin's push: {@code /VAADIN/push} below the prefix of the mapping
     */
    boolean isPushPath(String path) {
        return paths.isPushPath(path);
    }

    /**
     * Opens a WebSocket of Vaadin's push.
     *
     * @param session The WebSocket session
     * @param request The handshake request
     */
    void openPush(WebSocketSession session, HttpRequest<?> request) {
        AtmosphereWebSocket webSocket = new AtmosphereWebSocket(atmosphere.getAtmosphereConfig(), session, executor);
        webSockets.put(session.getId(), webSocket);
        NettyHttpServletRequest servletRequest = newRequest(request, InputStream.nullInputStream(), paths.split(request.getPath()));
        AtmosphereRequest atmosphereRequest = AtmosphereRequestImpl.wrap(servletRequest);
        AtmosphereResponse atmosphereResponse = AtmosphereResponseImpl.newInstance(atmosphere.getAtmosphereConfig(), atmosphereRequest, webSocket);
        webSocket.runInOrder(() -> {
            try {
                processor().open(webSocket, atmosphereRequest, atmosphereResponse);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /**
     * Hands a message of a WebSocket of Vaadin's push to Atmosphere.
     *
     * @param session The WebSocket session
     * @param message The message
     */
    void pushMessage(WebSocketSession session, String message) {
        AtmosphereWebSocket webSocket = webSockets.get(session.getId());
        if (webSocket != null) {
            webSocket.runInOrder(() -> processor().invokeWebSocketProtocol(webSocket, message));
        }
    }

    /**
     * Closes a WebSocket of Vaadin's push.
     *
     * @param session The WebSocket session
     * @param code    The close code
     */
    void closePush(WebSocketSession session, int code) {
        AtmosphereWebSocket webSocket = webSockets.remove(session.getId());
        if (webSocket != null) {
            webSocket.runInOrder(() -> processor().close(webSocket, code));
        }
    }

    private static void release(InputStream in, CloseableByteBody byteBody) {
        try {
            in.close();
        } catch (IOException e) {
            LOG.debug("Failed to close the body of a request", e);
        } finally {
            byteBody.close();
        }
    }

    private WebSocketProcessor processor() {
        return WebSocketProcessorFactory.getDefault().getWebSocketProcessor(atmosphere);
    }

    /**
     * @return The servlet WebSocket container, where Vaadin registers its endpoints
     */
    NettyServerContainer serverContainer() {
        return servletContext.getServerContainer();
    }

    /**
     * @param request A request of Vaadin
     * @return Its decoded path below the context path of the server
     */
    String relativePath(HttpRequest<?> request) {
        return paths.decodedRelative(request.getPath());
    }

    private NettyHttpServletRequest newRequest(HttpRequest<?> request, InputStream in, VaadinPaths.ServletPath path) {
        NettyHttpServletRequest servletRequest = new NettyHttpServletRequest(request, in, servletContext, sessionStore,
            path.servletPath(), path.pathInfo());
        servletRequest.setSessionIdResolvers(sessionIdResolvers);
        servletRequest.setUserRoles(userRoles);
        return servletRequest;
    }

    /**
     * Serves a request with the servlet, initialized on the first request if needed. A body the response spooled to a
     * file is deleted if the servlet fails.
     */
    private void serve(NettyHttpServletRequest servletRequest, NettyHttpServletResponse servletResponse) throws IOException, ServletException {
        try {
            initServlet();
            servlet.service(servletRequest, servletResponse);
        } catch (IOException | ServletException | RuntimeException e) {
            servletResponse.discard();
            throw e;
        }
    }

    /**
     * Initializes the servlet once, at startup or on the first request.
     */
    private void initServlet() throws ServletException {
        if (!servletInitialized) {
            synchronized (this) {
                if (!servletInitialized) {
                    servlet.init(servletConfig);
                    servletInitialized = true;
                }
            }
        }
    }

    /**
     * @return Whether the servlet was initialized
     */
    boolean isServletInitialized() {
        return servletInitialized;
    }

    /**
     * A session of Micronaut was deleted or expired: the attributes bound to it are unbound, Vaadin's session among
     * them, which closes its UIs and destroys its session-scoped beans.
     *
     * @param event The event of the destroyed session
     */
    @EventListener
    void onSessionDestroyed(SessionDestroyedEvent event) {
        NettyHttpSession.destroyed(event.getSource(), sessionStore, servletContext);
    }

    @PreDestroy
    void destroy() {
        if (servletInitialized) {
            servlet.destroy();
        }
        servletContext.destroy();
        deleteUploadDirectory();
    }
}
