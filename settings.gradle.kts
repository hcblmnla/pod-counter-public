pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "pod-counter-public"

include(
    "pod-counter-core",
    "pod-counter-jdbc",
    "pod-counter-quota",
    "pod-counter-spring-boot-starter",
    "pod-counter-integration-tests",
)
