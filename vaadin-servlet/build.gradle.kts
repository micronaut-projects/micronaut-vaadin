plugins {
    id("io.micronaut.build.internal.vaadin-module")
}

dependencies {
    annotationProcessor(mn.micronaut.inject.java)

    api(projects.micronautVaadinCore)
    api(mnServlet.micronaut.servlet.engine)
    implementation(libs.vaadin.flow.push)
    compileOnly(libs.jetty.ee10.servlet)

    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(mnServlet.micronaut.http.server.jetty)
    testImplementation(mnServlet.micronaut.servlet.websocket)
    testImplementation(libs.jetty.ee10.websocket.jakarta.server)
    testImplementation(mn.micronaut.http.client.jdk)
    testImplementation(mnSerde.micronaut.serde.jackson)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(mnTest.micronaut.test.junit5)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
    testRuntimeOnly(mnLogging.logback.classic)
}
