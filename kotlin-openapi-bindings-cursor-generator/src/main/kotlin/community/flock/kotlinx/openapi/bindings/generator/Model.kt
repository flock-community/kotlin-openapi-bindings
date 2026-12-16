package community.flock.kotlinx.openapi.bindings.generator

/** How a property is navigated by the generated cursor code. */
enum class Shape { Leaf, Navigable, Container, Union }

/** Whether a [Shape.Container] property is a `Map` or a `List`. */
enum class ContainerKind { MAP, LIST }

/**
 * A single model property, in primary-constructor declaration order.
 *
 * [printedType] is the Kotlin source type (simple names). [target] is the
 * qualified name of the navigable/union model type: the property's own type
 * for [Shape.Navigable]/[Shape.Union], or the element type `V` of a
 * [Shape.Container] (`Map<K, V>` / `List<V>`) when `V` is a discovered data
 * class or sealed interface. Containers therefore carry the element's model
 * info in [target]/[union] ([union] is set when the element is a sealed union);
 * [valuePrintedType] stays the declared element type and [keyPrintedType] the
 * map key type.
 */
data class PropertyModel(
    val name: String,
    val printedType: String,
    val nullable: Boolean,
    val shape: Shape,
    val container: ContainerKind?,
    val keyPrintedType: String?,
    val valuePrintedType: String?,
    val target: String?,
    val union: UnionModel?,
    val wrapper: String? = null,
    val creatable: Boolean = false,
)

/** A sealed union and its implementations, with optional auto-narrowing. */
data class UnionModel(
    val qualifiedName: String,
    val implementations: List<String>,
    val singleValue: String?,
)

/** A discovered model type: a data class or a sealed interface in the bindings package. */
data class ModelType(
    val simpleName: String,
    val qualifiedName: String,
    val isSealed: Boolean,
    val properties: List<PropertyModel>,
    val implementations: List<String>,
)
