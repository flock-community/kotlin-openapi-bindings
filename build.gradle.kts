plugins {
    id("root.publication")
    id("module.spotless")
    alias(libs.plugins.kotest.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
}

val projectGroup = libs.versions.group.id.get()
val projectVersion = System.getenv(libs.versions.from.env.get()) ?: libs.versions.default.get()

allprojects {
    group = projectGroup
    version = projectVersion

    repositories {
        mavenCentral()
    }
}
