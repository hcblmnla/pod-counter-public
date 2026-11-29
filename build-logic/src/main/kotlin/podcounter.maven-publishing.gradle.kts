import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import org.gradle.jvm.tasks.Jar

plugins {
    id("com.vanniktech.maven.publish")
}

val repositoryUrl = providers.gradleProperty("publicationRepositoryUrl")
    .orElse("https://github.com/hcblmnla/pod-counter-public")
    .get()
    .trimEnd('/')
    .removeSuffix(".git")

mavenPublishing {
    configure(KotlinJvm(javadocJar = JavadocJar.Empty()))
    publishToMavenCentral(automaticRelease = false)
    signAllPublications()

    pom {
        name.set(project.name)
        description.set("A Kotlin library for distributed rate limiting with local enforcement.")
        url.set(repositoryUrl)

        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/license/mit")
            }
        }

        developers {
            developer {
                id.set("hcblmnla")
                name.set("Daniil Serov")
            }
        }

        scm {
            url.set(repositoryUrl)
            connection.set("scm:git:$repositoryUrl.git")
            developerConnection.set("scm:git:$repositoryUrl.git")
        }
    }
}

val javadocArchive = tasks.named<Jar>("emptyJavadocJar") {
    from(rootProject.layout.projectDirectory.file("QUICKSTART.en.md"))
}

tasks.named("assemble") {
    dependsOn(javadocArchive)
}
