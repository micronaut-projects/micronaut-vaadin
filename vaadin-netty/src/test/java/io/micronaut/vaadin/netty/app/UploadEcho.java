package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinServletRequest;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;

/**
 * Answers {@code /upload-echo} with what Vaadin sees of the request: the parts and the parameters of a form, or the
 * raw body of another request.
 */
@Singleton
@Requires(property = "spec.name", value = "UploadTest")
public class UploadEcho implements VaadinServiceInitListener {

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.addRequestHandler((session, request, response) -> {
            if (!"/upload-echo".equals(request.getPathInfo())) {
                return false;
            }
            HttpServletRequest servletRequest = ((VaadinServletRequest) request).getHttpServletRequest();
            StringBuilder echo = new StringBuilder();
            String contentType = servletRequest.getContentType();
            if (contentType != null && contentType.startsWith("multipart/form-data")) {
                Collection<Part> parts;
                try {
                    parts = servletRequest.getParts();
                } catch (ServletException e) {
                    throw new IOException(e);
                }
                for (Part part : parts) {
                    if (part.getSubmittedFileName() != null) {
                        try (InputStream in = part.getInputStream()) {
                            echo.append(part.getSubmittedFileName()).append('=')
                                .append(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                                .append(" x-tag=").append(part.getHeaders("X-Tag")).append('\n');
                        }
                    }
                }
                servletRequest.getParameterMap().forEach((name, values) -> echo.append(name).append('=').append(Arrays.toString(values)).append('\n'));
            } else {
                try (InputStream in = servletRequest.getInputStream()) {
                    echo.append("raw=").append(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
            response.setStatus(200);
            response.setContentType("text/plain");
            try (OutputStream out = response.getOutputStream()) {
                out.write(echo.toString().getBytes(StandardCharsets.UTF_8));
            }
            return true;
        });
    }
}
