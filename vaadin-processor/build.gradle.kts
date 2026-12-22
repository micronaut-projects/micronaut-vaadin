plugins {
    id("io.micronaut.build.internal.vaadin-module")
}

dependencies {
    api(mn.micronaut.core.processor)

    testImplementation(mn.micronaut.inject.java.test)
    testImplementation(platform(libs.boms.vaadin.flow))
    testImplementation(libs.vaadin.flow.server)
    testImplementation(libs.vaadin.dev.server)
    testImplementation(mnServlet.servlet.api)
    testImplementation(mnTest.junit.jupiter.api)
    testImplementation(mnTest.junit.jupiter.params)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
}
