plugins {
    id("io.micronaut.build.internal.vaadin-module")
}

dependencies {
    annotationProcessor(mn.micronaut.inject.java)

    api(projects.micronautVaadinCore)
    api(mn.micronaut.http.server.netty)
    // Vaadin keeps its state in the HTTP session
    api(mnSession.micronaut.session)
    // push over WebSockets
    api(mn.micronaut.websocket)
    implementation(libs.vaadin.flow.push)
    // the servlet WebSocket API, which Vaadin's development server uses to proxy Vite: the Netty runtime serves
    // that proxy itself
    implementation(libs.managed.jakarta.websocket.api)
    implementation(libs.managed.jakarta.websocket.client.api)
    compileOnly(libs.vaadin.dev.server)
    // the push endpoints let Micronaut Security, when present, hand their access control to Vaadin
    compileOnly(mnSecurity.micronaut.security.annotations)
    compileOnly(mn.graalvm.nativeimage)

    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(mn.micronaut.http.client.jdk)
    testImplementation(mnSerde.micronaut.serde.jackson)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(libs.vaadin.dev.server)
    testImplementation(mnTest.micronaut.test.junit5)
    testImplementation(mnTest.junit.jupiter.params)
    testImplementation(libs.jimfs)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
    testRuntimeOnly(mnLogging.logback.classic)
}

tasks.test {
    // the tests run Vaadin, which writes the files of a frontend project into its project directory: one under
    // build/, rather than the module
    val vaadinProject = layout.buildDirectory.dir("vaadin-test-project")
    systemProperty("vaadin.project.basedir", vaadinProject.get().asFile.absolutePath)
    doFirst {
        vaadinProject.get().asFile.mkdirs()
    }
}
