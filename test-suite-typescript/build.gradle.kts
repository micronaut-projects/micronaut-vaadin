plugins {
    id("java-library")
    id("io.micronaut.build.internal.vaadin-tests")
    id("io.micronaut.build.internal.typescript")
}

dependencies {
    // The views are written in Java, and use beans written in TypeScript
    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)

    testImplementation("io.micronaut:micronaut-context-typescript")
    testImplementation(projects.micronautVaadinCore)
    testImplementation(projects.micronautVaadinBrowserlessTest)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(mnTest.micronaut.test.junit5)
    testRuntimeOnly(mnLogging.logback.classic)
}
