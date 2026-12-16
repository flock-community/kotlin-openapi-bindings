package community.flock.kotlinx.openapi.bindings.generator

import java.io.File

/** Builds the hybrid cursor plan over the compiled model and emits it. */
object Generator {
    fun generate(outputDir: File) {
        HybridGenerator.generate(outputDir)
    }
}

/** CLI entry point: `main <outputDir>`. */
fun main(args: Array<String>) {
    require(args.isNotEmpty()) { "Usage: main <outputDir>" }
    Generator.generate(File(args[0]))
}
