plugins {
    id("module.publication")
    alias(libs.plugins.kotest.multiplatform)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlinx.serialization)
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
