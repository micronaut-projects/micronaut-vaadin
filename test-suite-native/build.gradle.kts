plugins {
    id("java-library")
    id("io.micronaut.build.internal.vaadin-tests")
    id("org.graalvm.buildtools.native")
}

// The browser test application as a native executable on Netty, in production mode. The views, the
// production bundle and the token file that turns production mode on come from the jar of
// test-suite-production, so that Vaadin's Gradle plugin builds the bundle once. The browser tests run on
// the JVM and drive the executable
dependencies {
    annotationProcessor(mn.micronaut.inject.java)
    // registers the views of this project, such as the translated one, as those of test-suite-production are
    annotationProcessor(projects.micronautVaadinProcessor)
    implementation(projects.testSuiteProduction) {
        // only its jar: the servlet runtime it runs on is replaced with Netty
        isTransitive = false
    }
    implementation(projects.micronautVaadinNetty)
    implementation(mnSerde.micronaut.serde.jackson)
    implementation(libs.vaadin.core.components)
    runtimeOnly(mnLogging.logback.classic)

    testImplementation(libs.playwright)
    testImplementation(mnTest.junit.jupiter.api)
}

graalvmNative {
    toolchainDetection = false
    binaries {
        named("main") {
            mainClass = "io.micronaut.vaadin.nativeimage.Application"
            // an executable, not the shared library the plugin builds for a java-library project
            sharedLibrary = false
            buildArgs.add("-H:+ReportExceptionStackTraces")
            resources.autodetect()
        }
    }
}
tasks.named<Test>("test") {
    // the tests drive the native executable: nativeBrowserTest builds it, then runs them
    enabled = false
}

val nativeBrowserTest by tasks.registering(Test::class) {
    description = "Runs the browser tests against the native executable"
    group = "verification"
    // the executable that nativeCompile builds, with its platform-specific name: an input of the tests, so that
    // they run again when it is rebuilt, with other options for example
    dependsOn("nativeCompile")
    val executable = tasks.named<org.graalvm.buildtools.gradle.tasks.BuildNativeImageTask>("nativeCompile").flatMap { it.outputFile }
    inputs.file(executable).withPropertyName("nativeExecutable").withPathSensitivity(PathSensitivity.NONE)
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    // the message of a failure, which the summary of the build omits otherwise
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dnative.executable=${executable.get().asFile.absolutePath}") })
    // CI keeps no test reports: a failure is reported in full in the log, with the output of the test
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

tasks.named("nativeTest") {
    // the GraalVM CI workflow runs the nativeTest task of each project: here it runs the browser tests
    // against the executable, rather than compiling the tests themselves into a native image
    enabled = false
    dependsOn(nativeBrowserTest)
}

tasks.named("nativeTestCompile") {
    enabled = false
}
