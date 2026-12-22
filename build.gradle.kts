plugins {
    id("io.micronaut.build.internal.parent")
}

// The test suites exercise the modules end to end (browsers, HTTP, servlet containers, security): their test runs
// count toward the coverage of the modules' classes in the aggregate report that SonarCloud reads
dependencies {
    subprojects.filter { it.name.startsWith("test-suite") }.forEach { "jacocoAggregation"(it) }
}

// the guide shows the version of Vaadin's Gradle plugin that the build uses, from the version catalog
tasks.withType<io.micronaut.build.docs.PublishGuideTask>().configureEach {
    properties.put("vaadinVersion", libs.versions.managed.vaadin.asProvider().get())
}
