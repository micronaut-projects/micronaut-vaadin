plugins {
    id("java-library")
    id("io.micronaut.build.internal.vaadin-tests")
    id("io.micronaut.build.internal.python")
}

dependencies {
    // Annotation processors MUST be testImplementation (not testAnnotationProcessor): the Python
    // compiler takes the compile classpath as its annotation processor path.
    testImplementation(mn.micronaut.inject.python.test)
    testImplementation(mn.micronaut.context.python)
    testImplementation(projects.micronautVaadinProcessor)

    testImplementation(projects.micronautVaadinCore)
    testImplementation(projects.micronautVaadinSecurity)
    testImplementation(projects.micronautVaadinBrowserlessTest)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(mnTest.micronaut.test.junit5)
    testImplementation(mnTest.junit.jupiter.api)
    testRuntimeOnly(mnLogging.logback.classic)
}

tasks.withType<Test>().configureEach {
    systemProperty("micronaut.python.pool.enabled", "false")
}

// GreetingViewTest, the Python sample of the testing guide, calls the generic navigate(...), find(...) and test(...)
// of its Java base, which need micronaut-core#13543, not released yet: it is compiled with -Ppython-views, against a
// micronaut-core that has it, passed with --include-build. GreetingViewNavigationTest covers the view until then
if (providers.gradleProperty("python-views").isPresent) {
    // one source root: the compiler names the packages of a second root after its directory
    val mergedPythonSources = tasks.register<Sync>("mergePythonViewSources") {
        group = "build"
        description = "Merges the Python test sources with the Python view samples into one source root"
        from(layout.projectDirectory.dir("src/test/python"))
        from(layout.projectDirectory.dir("src/test/python-views"))
        into(layout.buildDirectory.dir("python-views-sources"))
    }
    tasks.named<io.micronaut.build.python.PythonCompile>("compileTestPython") {
        dependsOn(mergedPythonSources)
        source.setFrom(mergedPythonSources.map { it.destinationDir })
    }
}
