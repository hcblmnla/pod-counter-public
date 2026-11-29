plugins {
    id("podcounter.kotlin-library")
    id("podcounter.maven-publishing")
}

dependencies {
    api(project(":pod-counter-core"))
}
