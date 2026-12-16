plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(project(":kotlin-openapi-bindings-core"))
    implementation(kotlin("reflect"))
    testImplementation(libs.bundles.kotlin.test)
    testImplementation(libs.bundles.kotest)
}

kotlin {
    jvmToolchain(libs.versions.java.get().toInt())
}

val generateCursors by tasks.registering(JavaExec::class) {
    group = "build"
    mainClass.set("community.flock.kotlinx.openapi.bindings.generator.MainKt")
    classpath = sourceSets["main"].runtimeClasspath
    args(layout.projectDirectory.dir("../kotlin-openapi-bindings-cursor/src/commonMain/kotlin/community/flock/kotlinx/openapi/bindings/cursor/generated").asFile.absolutePath)
    outputs.upToDateWhen { false }
}
