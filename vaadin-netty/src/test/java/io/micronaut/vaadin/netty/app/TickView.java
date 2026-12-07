package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Updates the page from a background thread while it is shown, every 200 milliseconds: the updates
 * only reach the client by push.
 */
@Route("ticks")
public class TickView extends VerticalLayout {

    public static final String TICK = "tick ";

    private static final ScheduledExecutorService TICKER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ticker");
        thread.setDaemon(true);
        return thread;
    });

    private final Span status = new Span("waiting");
    private final AtomicInteger ticks = new AtomicInteger();
    private java.util.concurrent.ScheduledFuture<?> ticker;

    public TickView() {
        add(status);
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        UI ui = attachEvent.getUI();
        ticker = TICKER.scheduleAtFixedRate(() -> ui.access(() -> status.setText(TICK + ticks.incrementAndGet())),
            200, 200, TimeUnit.MILLISECONDS);
    }

    @Override
    protected void onDetach(DetachEvent detachEvent) {
        ticker.cancel(false);
    }
}
