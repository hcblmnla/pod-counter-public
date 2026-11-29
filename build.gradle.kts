plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.detekt)
}

repositories {
    mavenCentral()
}

detekt {
    config.setFrom("config/detekt/detekt.yml")
    source.setFrom(fileTree(projectDir) {
        include("**/*.kt", "**/*.kts")
        exclude("**/build/**", "**/.gradle/**", "**/.idea/**", "**/.kotlin/**")
    })
}
