plugins {
    id("podcounter.kotlin-library")
    id("podcounter.maven-publishing")
}

dependencies {
    api(project(":pod-counter-quota"))
    api(project(":pod-counter-jdbc"))
    api(platform(libs.spring.boot.bom))
    api(libs.spring.boot.starter.jdbc)
    implementation(libs.kotlin.reflect)
    runtimeOnly(libs.postgresql)
    compileOnly(libs.micrometer.core)
    testImplementation(libs.micrometer.core)
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.assertj.core)
}
