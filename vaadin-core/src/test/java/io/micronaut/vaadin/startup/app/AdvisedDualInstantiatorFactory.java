package io.micronaut.vaadin.startup.app;

import com.vaadin.flow.di.Instantiator;
import com.vaadin.flow.di.InstantiatorFactory;
import com.vaadin.flow.server.VaadinService;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

@Singleton
@Requires(property = "spec.name", value = "AdvisedDualServiceTest")
public class AdvisedDualInstantiatorFactory implements InstantiatorFactory {

    @Override
    @TestAdvised
    public Instantiator createInstantitor(VaadinService service) {
        return null;
    }
}
