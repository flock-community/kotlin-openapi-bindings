import org.gradle.api.publish.maven.MavenPublication

plugins {
    id("module.publication")
    alias(libs.plugins.kotest.multiplatform)
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    macosX64()
    macosArm64()
    linuxX64()
    mingwX64()
    js(IR) {
        nodejs()
    }
    jvm {
        jvm {
            withJava()
            java {
                toolchain {
                    languageVersion.set(JavaLanguageVersion.of(libs.versions.java.get()))
                }
            }
        }
    }
    sourceSets {
        commonMain {
            dependencies {
                api(project(":kotlin-openapi-bindings-core"))
                implementation(libs.kotlinx.serialization)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.bundles.kotlin.test)
                implementation(libs.bundles.kotest)
            }
        }
    }
}

publishing {
    publications.withType<MavenPublication> {
        pom {
            name.set("Kotlin OpenAPI Bindings Cursor")
            description.set("Cursor DSL for editing parsed OpenAPI specifications")
        }
    }
}
