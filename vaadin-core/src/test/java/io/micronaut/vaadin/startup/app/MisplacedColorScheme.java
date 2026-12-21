package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.page.ColorScheme;
import io.micronaut.context.annotation.Requires;

// @ColorScheme belongs on the application shell: Vaadin refuses to start with it here
@ColorScheme(ColorScheme.Value.DARK)
@Tag("div")
@Requires(property = "spec.name", value = "MisplacedColorSchemeTest")
public class MisplacedColorScheme extends Component {
}
