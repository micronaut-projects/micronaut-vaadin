package io.micronaut.vaadin.browserless.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import io.micronaut.context.annotation.Requires;

@Route(value = "advised", layout = AdvisedLayout.class)
@Requires(property = "spec.name", value = "AdvisedRouteTest")
public class AdvisedView extends Div {

    @TestAdvice
    public String greeting() {
        return "hello";
    }
}
