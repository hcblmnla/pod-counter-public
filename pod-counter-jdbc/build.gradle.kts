plugins {
    id("podcounter.kotlin-library")
    `java-test-fixtures`
    id("podcounter.maven-publishing")
}

dependencies {
    api(project(":pod-counter-core"))
    api(platform(libs.spring.boot.bom))
    api(libs.spring.jdbc)
    testFixturesImplementation(libs.testcontainers.postgresql)
    testFixturesRuntimeOnly(libs.postgresql)

    constraints {
        api(libs.commons.codec) {
            because("Commons Codec fixes for CVE-2026-119078 and CVE-2026-124077")
        }
    }
}

tasks.test {
    systemProperty(
        "podcounter.test.postgres.image",
        "postgres:${libs.versions.postgres.image.get()}",
    )
}

tasks.processTestFixturesResources {
    from("schema.sql") {
        into("podcounter/jdbc")
    }
}

components.named<AdhocComponentWithVariants>("java") {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesSourcesElements"]) { skip() }
}
