package community.flock.kotlinx.openapi.bindings.generator

/**
 * The normalized type of a shared cursor property.
 *
 * Concrete versions often spell the same field with versioned types
 * (`OpenAPIV30Operation?` versus `OpenAPIV31Operation?`). Normalization maps
 * both to the shared model family (`Operation?`), which is what the shared
 * cursor exposes.
 */
sealed interface SharedValueType {
    /** The type as printed in generated source, without the property's trailing `?`. */
    val printedBase: String

    val canonical: String

    data class Leaf(val typeName: String) : SharedValueType {
        override val printedBase: String = typeName
        override val canonical: String = "L:$typeName"
    }

    data class Navigable(val target: String) : SharedValueType {
        override val printedBase: String = target
        override val canonical: String = "N:$target"
    }

    data class Container(
        val kind: ContainerKind,
        val keyType: String?,
        val valueType: String,
        val target: String?,
        val isUnion: Boolean = false,
        val unionSingle: String? = null,
    ) : SharedValueType {
        override val printedBase: String = when (kind) {
            ContainerKind.MAP -> "Map<$keyType, $valueType>"
            ContainerKind.LIST -> "List<$valueType>"
        }

        override val canonical: String = "C:$kind:$printedBase:$target:$isUnion:$unionSingle"
    }

    data class Union(
        val target: String,
        val singleValue: String?,
        val hasReference: Boolean,
    ) : SharedValueType {
        override val printedBase: String = target
        override val canonical: String = "U:$target:$singleValue:$hasReference"
    }
}

/** One concrete version's occurrence of a shared property. */
data class SharedVariant(
    val owner: String,
    val ownerQualified: String,
    val property: PropertyModel,
)

/** A property declared on a shared model, with the concrete variants that have it. */
data class SharedProperty(
    val name: String,
    val type: SharedValueType,
    val nullable: Boolean,
    val variants: List<SharedVariant>,
    val implementations: List<String>,
    val creatableAny: Boolean,
) {
    val supportedByAll: Boolean get() = variants.size == implementations.size

    val variantByName: Map<String, SharedVariant> = variants.associateBy { it.owner }
}

/** A shared sealed interface: either a model family with properties or a marker union. */
data class SharedType(
    val simpleName: String,
    val qualifiedName: String,
    val isUnion: Boolean,
    /** True for the version umbrella roots (`OpenAPIModel`, `OpenAPIV3Model`, `OpenAPIV2Model`). */
    val isRoot: Boolean,
    val implementations: List<String>,
    val properties: List<SharedProperty>,
    val unionTargets: List<String>,
)
