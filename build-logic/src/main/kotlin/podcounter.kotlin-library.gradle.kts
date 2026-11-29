plugins {
    `java-library`
    kotlin("jvm")
}

val catalog = versionCatalogs.named("libs")

group = "io.github.hcblmnla"
version = catalog.findVersion("project").get().requiredVersion

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(catalog.findVersion("java").get().requiredVersion.toInt())
}

dependencies {
    testImplementation(catalog.findBundle("kotest").get())
    testRuntimeOnly(catalog.findLibrary("junit-launcher").get())
}

tasks.test {
    useJUnitPlatform()
}
