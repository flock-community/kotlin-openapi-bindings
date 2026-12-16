package community.flock.kotlinx.openapi.bindings.generator

import java.io.File

/**
 * The hybrid plan: shared-by-default cursor families, plus concrete/common
 * cursor types that cannot be expressed through a shared interface.
 *
 * [shared] contains the complete sealed shared families and marker unions
 * emitted by [SharedEmitter]. [concrete] contains, for [Emitter]:
 * - the unversioned shared data classes (`InfoObject`, `Server`, ...);
 * - concrete version slices containing only properties that the shared layer
 *   omitted (conflicting types, unshared object graphs or incomplete unions);
 * - the reachable unshared concrete types/unions needed by those properties
 *   (`Discriminator`, `OAuthFlows`, `Example`, `TypeDefinition`, ...).
 */
data class HybridPlan(
    val shared: List<SharedType>,
    val concrete: List<ModelType>,
)

/**
 * Builds and emits the hybrid cursor: a single generator pipeline that emits
 * shared generic cursors and only the concrete specifics that matter.
 */
object HybridGenerator {

    fun plan(): HybridPlan {
        val discovered = Discovery.discover()
        val discoveredByQualified = discovered.associateBy { it.qualifiedName }
        val shared = SharedDiscovery.discover()

        val concreteToFamilies = linkedMapOf<String, MutableSet<String>>()
        shared.filter { !it.isUnion }.forEach { family ->
            family.implementations.forEach { implementation ->
                concreteToFamilies.getOrPut(implementation) { linkedSetOf() }.add(family.simpleName)
            }
        }
        val sharedPropertyNames = concreteToFamilies.mapValues { (_, families) ->
            shared.filter { !it.isUnion && it.simpleName in families }
                .flatMap { family -> family.properties.map { it.name } }
                .toSet()
        }

        val common = discovered
            .filter { type -> type.simpleName in SharedDiscovery.SHARED_DATA }
            .sortedBy { it.simpleName }

        val specifics = linkedMapOf<String, ModelType>()
        val queue = ArrayDeque<ModelType>()
        fun add(type: ModelType) {
            if (specifics.putIfAbsent(type.qualifiedName, type) == null) queue += type
        }

        discovered
            .filter { !it.isSealed && it.simpleName in concreteToFamilies }
            .forEach { type ->
                val covered = sharedPropertyNames[type.simpleName].orEmpty()
                val specificProperties = type.properties.filter { it.name !in covered }
                if (specificProperties.isNotEmpty()) {
                    add(type.copy(properties = specificProperties, implementations = emptyList()))
                }
            }

        fun addTarget(qualifiedName: String) {
            val target = discoveredByQualified[qualifiedName] ?: return
            if (target.simpleName in concreteToFamilies) return
            if (target.simpleName in SharedDiscovery.SHARED_DATA) return
            add(target)
        }

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current.isSealed) {
                current.implementations.forEach(::addTarget)
            } else {
                current.properties.forEach { property ->
                    property.target?.let(::addTarget)
                }
            }
        }

        return HybridPlan(
            shared = shared,
            concrete = (common + specifics.values).sortedBy { it.simpleName },
        )
    }

    fun generate(outputDir: File): HybridPlan {
        val plan = plan()
        outputDir.mkdirs()
        clearKotlinFiles(outputDir)
        SharedEmitter.emit(plan.shared, File(outputDir, "shared"))
        Emitter.emit(plan.concrete, outputDir)
        return plan
    }

    private fun clearKotlinFiles(directory: File) {
        directory.listFiles()?.forEach { file ->
            if (file.isDirectory) {
                clearKotlinFiles(file)
            } else if (file.name.endsWith(".kt")) {
                file.delete()
            }
        }
    }
}
