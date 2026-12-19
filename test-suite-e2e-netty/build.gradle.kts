plugins {
    id("java-library")
    id("io.micronaut.build.internal.vaadin-tests")
}

// The browser tests of test-suite-e2e, on Netty
val e2eTests = project(":test-suite-e2e").file("src/test")
sourceSets {
    named("test") {
        java.srcDir(File(e2eTests, "java"))
        resources.srcDir(File(e2eTests, "resources"))
    }
}

dependencies {
    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(projects.micronautVaadinNetty)
    testImplementation(mnSerde.micronaut.serde.jackson)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(libs.vaadin.dev.server)
    testImplementation(libs.managed.vaadin.dev.bundle)
    testImplementation(libs.playwright)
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
