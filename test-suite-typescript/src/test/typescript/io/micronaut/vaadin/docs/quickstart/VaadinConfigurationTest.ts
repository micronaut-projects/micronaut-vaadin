import { Property } from "java:io.micronaut.context.annotation";
import { MicronautTest } from "java:io.micronaut.test.extensions.junit5.annotation";
import { VaadinConfigurationProperties } from "java:io.micronaut.vaadin";
import { Inject } from "java:jakarta.inject";
import { Assertions, Test } from "java:org.junit.jupiter.api";

@MicronautTest({ startApplication: false })
@Property({ name: "vaadin.url-mapping", value: "/ui/*" })
@Property({ name: "vaadin.exclude-urls", value: "/api/**,/health" })
export class VaadinConfigurationTest {

    // tag::config[]
    @Inject private vaadin!: VaadinConfigurationProperties; // <1>

    @Test
    readsTheVaadinConfiguration(): void {
        Assertions.assertEquals("/ui/*", this.vaadin.getUrlMapping()); // <2>
        Assertions.assertEquals("/api/**,/health", [...this.vaadin.getExcludeUrls()].join());
    }
    // end::config[]
}
