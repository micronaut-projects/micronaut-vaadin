package io.micronaut.vaadin.servlet.app;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Updates the page from a background thread once it is shown: the update only reaches the client by push.
 */
@Route("auto-push")
public class AutoPushView extends VerticalLayout {

    public static final String PUSHED = "pushed from the server";

    private final Span status = new Span("waiting");

    public AutoPushView() {
        add(status);
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        UI ui = attachEvent.getUI();
        CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS)
            .execute(() -> ui.access(() -> status.setText(PUSHED)));
    }
}
