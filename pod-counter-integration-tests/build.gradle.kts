plugins {
    id("podcounter.kotlin-library")
}

dependencies {
    testImplementation(project(":pod-counter-spring-boot-starter"))
    testImplementation(testFixtures(project(":pod-counter-jdbc")))
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.resilience4j.ratelimiter)
}

tasks.jar {
    enabled = false
}

tasks.test {
    systemProperty(
        "podcounter.test.postgres.image",
        "postgres:${libs.versions.postgres.image.get()}",
    )
}
