package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.router.Route;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Has nothing to push, unless a test updates it.
 */
@Route("idle")
public class IdleView extends Span {

    /**
     * The UI that showed the view last.
     */
    public static final AtomicReference<UI> SHOWN = new AtomicReference<>();

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        SHOWN.set(attachEvent.getUI());
    }
}
