import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.`maven-publish`
import org.gradle.plugins.signing.Sign

plugins {
    `maven-publish`
    signing
}

publishing {
    publications {
        withType<MavenPublication> {
            artifact(
                tasks.register("${name}JavadocJar", Jar::class) {
                    archiveClassifier.set("javadoc")
                    archiveAppendix.set(this@withType.name)
                },
            )
            pom {
                name.set("Flock. community")
                description.set("Kotlin openapi bindings")
                licenses {
                    license {
                        name.set("MIT")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                url.set("https://flock.community")
                issueManagement {
                    system.set("Github")
                    url.set("https://github.com/flock-community/kotlin-openapi-bindings/issues")
                }
                scm {
                    connection.set("https://github.com/flock-community/kotlin-openapi-bindings.git")
                    url.set("https://github.com/flock-community/kotlin-openapi-bindings")
                }
                developers {
                    developer {
                        name.set("Willem Veelenturf")
                        email.set("willem.veelenturf@flock.community")
                    }
                }
            }
        }
    }
}

signing {
    setRequired { System.getenv("GPG_PRIVATE_KEY") != null }
    useInMemoryPgpKeys(
        System.getenv("GPG_PRIVATE_KEY"),
        System.getenv("GPG_PASSPHRASE"),
    )
    sign(publishing.publications)
}

// Kotlin/Native test compilations read the whole main klib directory, and signing a native
// publication writes its .asc next to that klib. Gradle rejects the overlap as a missing task
// dependency (https://youtrack.jetbrains.com/issue/KT-61313), so sign after the tests are built.
tasks.withType<Sign>().configureEach {
    val target = name.removePrefix("sign").removeSuffix("Publication")
    mustRunAfter(tasks.matching { it.name == "compileTestKotlin$target" || it.name == "linkDebugTest$target" })
}
