plugins {
    id("io.micronaut.build.internal.vaadin-module")
}

dependencies {
    annotationProcessor(mn.micronaut.inject.java)

    api(projects.micronautVaadinCore)
    api(mnSecurity.micronaut.security)
    // the authentication of Vaadin's requests on a servlet container, used when vaadin-servlet is present
    compileOnly(projects.micronautVaadinServlet)
    // the roles of the users of Vaadin's requests on Netty, used when vaadin-netty is present
    compileOnly(projects.micronautVaadinNetty)
    // the Micronaut session of Vaadin's requests on a servlet container, used when Micronaut Session is present
    compileOnly(mnSession.micronaut.session)

    testAnnotationProcessor(mn.micronaut.inject.java)
    testAnnotationProcessor(projects.micronautVaadinProcessor)
    testImplementation(projects.micronautVaadinNetty)
    testImplementation(projects.micronautVaadinServlet)
    testImplementation(mn.micronaut.http.client.jdk)
    testImplementation(mnSerde.micronaut.serde.jackson)
    testImplementation(libs.managed.vaadin.core)
    testImplementation(mnTest.micronaut.test.junit5)
    testRuntimeOnly(mnTest.junit.jupiter.engine)
    testRuntimeOnly(mnTest.junit.platform.launcher)
    testRuntimeOnly(mnLogging.logback.classic)
}
