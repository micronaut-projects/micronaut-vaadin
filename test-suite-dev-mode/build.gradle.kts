plugins {
    id("java-library")
    id("io.micronaut.build.internal.vaadin-tests")
}

// Vaadin's development mode on Jetty, with the pre-built development bundle: no Node.js is needed while
// the application uses only Vaadin's own components
dependencies {
    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(projects.micronautVaadinServlet)
    testImplementation(mnServlet.micronaut.http.server.jetty)
    testImplementation(mn.micronaut.http.client.jdk)
    testImplementation(mnSerde.micronaut.serde.jackson)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(libs.vaadin.dev.server)
    testImplementation(libs.managed.vaadin.dev.bundle)
    testImplementation(mnTest.micronaut.test.junit5)
    testRuntimeOnly(mnLogging.logback.classic)
}

tasks.withType<Test>().configureEach {
    // development mode writes generated frontend files into the project: keep them under build/
    val projectDir = layout.buildDirectory.dir("vaadin-project")
    doFirst {
        projectDir.get().asFile.mkdirs()
    }
    systemProperty("vaadin.project.basedir", projectDir.get().asFile.absolutePath)
}
