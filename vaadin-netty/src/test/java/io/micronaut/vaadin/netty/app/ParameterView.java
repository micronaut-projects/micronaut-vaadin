package io.micronaut.vaadin.netty.app;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.BeforeEvent;
import com.vaadin.flow.router.HasUrlParameter;
import com.vaadin.flow.router.Route;

/**
 * Shows the parameter of its URL.
 */
@Route("parameter")
public class ParameterView extends Div implements HasUrlParameter<String> {

    @Override
    public void setParameter(BeforeEvent event, String parameter) {
        setText("Parameter: " + parameter);
    }
}
