package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.page.Viewport;
import io.micronaut.context.annotation.Requires;

// @Viewport belongs on the application shell: Vaadin refuses to start with it here
@Viewport("width=device-width")
@Tag("div")
@Requires(property = "spec.name", value = "MisplacedAnnotationTest")
public class MisplacedViewport extends Component {
}
