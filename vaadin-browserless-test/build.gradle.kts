plugins {
    id("io.micronaut.build.internal.vaadin-module")
}

dependencies {
    annotationProcessor(mn.micronaut.inject.java)

    api(projects.micronautVaadinCore)
    api(platform(libs.boms.vaadin.browserless.test))
    api(libs.vaadin.browserless.test.junit6)
    api(mnTest.micronaut.test.junit5)
    // The testers reference every free component; applications bring the ones they use
    compileOnly(libs.managed.vaadin.core)

    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(libs.managed.vaadin.core)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
    testRuntimeOnly(mnLogging.logback.classic)
}
