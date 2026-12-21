package io.micronaut.vaadin.startup.app;

import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

@Singleton
@Requires(property = "spec.name", value = "AdvisedDualServiceTest")
public class AdvisedSingleServiceImpl implements AdvisedSingleService {

    @Override
    @TestAdvised
    public String ping() {
        return "pong";
    }
}
