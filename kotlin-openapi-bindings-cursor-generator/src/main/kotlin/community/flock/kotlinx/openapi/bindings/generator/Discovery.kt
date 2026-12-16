package community.flock.kotlinx.openapi.bindings.generator

import community.flock.kotlinx.openapi.bindings.OpenAPIV2Model
import community.flock.kotlinx.openapi.bindings.OpenAPIV3Model
import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

/**
 * Reflects over the compiled bindings model and returns the navigable types.
 *
 * Discovery starts from the `OpenAPIV3Model` and `OpenAPIV2Model` version
 * umbrellas, records each umbrella (with empty properties, since its own
 * interface properties would pull in the shared marker supertypes) and visits
 * its sealed implementations. From a concrete root it walks property types
 * depth-first (descending into `Map`/`List` arguments) and includes every data
 * class and sealed interface in the bindings package. Non-data classes, enums
 * and inline value classes are leaves: they are never recursed into and get no
 * [ModelType]. Sealed implementations are recorded by qualified name;
 * data-class and sealed ones are visited recursively. Shared types reached from
 * more than one version are recorded once, keyed by qualified name.
 */
object Discovery {

    private const val PACKAGE = "community.flock.kotlinx.openapi.bindings"

    fun discover(): List<ModelType> {
        val found = linkedMapOf<String, ModelType>()
        visitUmbrella(OpenAPIV3Model::class, found)
        visitUmbrella(OpenAPIV2Model::class, found)
        return found.values.sortedBy { it.simpleName }
    }

    /**
     * Records the umbrella itself (sealed, no properties) and then discovers
     * every concrete version root beneath it. The umbrella's own interface
     * properties (`openapi`/`components` on v3, `swagger` etc. on v2) are
     * deliberately not traversed: they are declared against the shared marker
     * interfaces and would pull every version in through them.
     */
    private fun visitUmbrella(kClass: KClass<*>, found: MutableMap<String, ModelType>) {
        val qualifiedName = kClass.qualifiedName ?: return
        if (found.containsKey(qualifiedName)) return
        found[qualifiedName] = ModelType(
            simpleName = kClass.simpleName!!,
            qualifiedName = qualifiedName,
            isSealed = true,
            properties = emptyList(),
            implementations = kClass.sealedSubclasses.mapNotNull { it.qualifiedName }.sorted(),
        )
        kClass.sealedSubclasses.forEach { visit(it, found) }
    }

    private fun visit(kClass: KClass<*>, found: MutableMap<String, ModelType>) {
        val qualifiedName = kClass.qualifiedName ?: return
        if (found.containsKey(qualifiedName)) return
        if (!isModel(kClass)) return

        val parameters = kClass.primaryConstructor?.parameters
        val properties: List<PropertyModel>
        val propertyTypes: List<KType>
        if (parameters != null) {
            properties = parameters.map { toProperty(it.name!!, it.type) }
            propertyTypes = parameters.map { it.type }
        } else {
            val members = kClass.memberProperties.sortedBy { it.name }
            properties = members.map { toProperty(it.name, it.returnType) }
            propertyTypes = members.map { it.returnType }
        }

        val implementations = if (kClass.isSealed) {
            kClass.sealedSubclasses.mapNotNull { it.qualifiedName }.sorted()
        } else {
            emptyList()
        }

        found[qualifiedName] = ModelType(
            simpleName = kClass.simpleName!!,
            qualifiedName = qualifiedName,
            isSealed = kClass.isSealed,
            properties = properties,
            implementations = implementations,
        )

        propertyTypes.forEach { descend(it, found) }
        if (kClass.isSealed) {
            kClass.sealedSubclasses.forEach { visit(it, found) }
        }
    }

    private fun descend(type: KType, found: MutableMap<String, ModelType>) {
        val classifier = type.classifier as? KClass<*> ?: return
        if (classifier == Map::class || classifier == List::class) {
            type.arguments.forEach { argument -> argument.type?.let { descend(it, found) } }
        } else {
            val wrapper = mapWrapperInfo(classifier)
            if (wrapper != null) {
                descend(wrapper.second, found)
            } else {
                visit(classifier, found)
            }
        }
    }

    /**
     * An `AbstractMap` wrapper is a hand-written map class with a custom
     * serializer (`OpenAPIV20Links`, `OpenAPIV31Callbacks`). It is a leaf for
     * navigation purposes, but its element type still has to be discovered so a
     * wrapper property can be exposed as a plain map. Returns the key and value
     * types of its `AbstractMap<K, V>` supertype.
     */
    private fun mapWrapperInfo(kClass: KClass<*>): Pair<KType, KType>? {
        if (kClass.isData || kClass.isSealed) return null
        val supertype = kClass.supertypes.firstOrNull { it.classifier == AbstractMap::class } ?: return null
        val key = supertype.arguments.getOrNull(0)?.type ?: return null
        val value = supertype.arguments.getOrNull(1)?.type ?: return null
        return key to value
    }

    private fun toProperty(name: String, type: KType): PropertyModel {
        val classifier = type.classifier as? KClass<*>
        val wrapperInfo = classifier?.let { mapWrapperInfo(it) }
        if (wrapperInfo != null) {
            val (keyType, valueType) = wrapperInfo
            val modelClassifier = (valueType.classifier as? KClass<*>)?.takeIf { isModel(it) }
            return PropertyModel(
                name = name,
                printedType = TypePrinter.print(type),
                nullable = type.isMarkedNullable,
                shape = Shape.Container,
                container = ContainerKind.MAP,
                keyPrintedType = TypePrinter.print(keyType),
                valuePrintedType = TypePrinter.print(valueType),
                target = modelClassifier?.qualifiedName,
                union = modelClassifier?.takeIf { it.isSealed }?.let { unionOf(it) },
                wrapper = classifier.qualifiedName,
                creatable = true,
            )
        }
        val shape = shapeOf(classifier)
        val container = when (classifier) {
            Map::class -> ContainerKind.MAP
            List::class -> ContainerKind.LIST
            else -> null
        }
        val keyPrintedType = if (container == ContainerKind.MAP) {
            type.arguments.getOrNull(0)?.type?.let { TypePrinter.print(it) }
        } else {
            null
        }
        val valueArgument = when (container) {
            ContainerKind.MAP -> type.arguments.getOrNull(1)
            ContainerKind.LIST -> type.arguments.getOrNull(0)
            else -> null
        }
        val valuePrintedType = valueArgument?.type?.let { TypePrinter.print(it) }
        val modelClassifier = when (shape) {
            Shape.Navigable, Shape.Union -> classifier
            Shape.Container -> (valueArgument?.type?.classifier as? KClass<*>)?.takeIf { isModel(it) }
            Shape.Leaf -> null
        }
        val target = modelClassifier?.qualifiedName
        val union = modelClassifier?.takeIf { it.isSealed }?.let { unionOf(it) }
        val creatable = when (shape) {
            Shape.Leaf -> false
            Shape.Container -> true
            Shape.Navigable -> modelClassifier?.let { allDefaultParameters(it) } ?: false
            Shape.Union ->
                union?.singleValue
                    ?.let { single -> modelClassifier?.sealedSubclasses?.firstOrNull { it.qualifiedName == single } }
                    ?.let { allDefaultParameters(it) } ?: false
        }
        return PropertyModel(
            name = name,
            printedType = TypePrinter.print(type),
            nullable = type.isMarkedNullable,
            shape = shape,
            container = container,
            keyPrintedType = keyPrintedType,
            valuePrintedType = valuePrintedType,
            target = target,
            union = union,
            creatable = creatable,
        )
    }

    /** True when the class can be instantiated with no arguments (`X()`). */
    private fun allDefaultParameters(kClass: KClass<*>): Boolean = kClass.primaryConstructor?.parameters?.all { it.isOptional } == true

    private fun shapeOf(classifier: KClass<*>?): Shape = when {
        classifier == null -> Shape.Leaf
        classifier == Map::class || classifier == List::class -> Shape.Container
        isModel(classifier) && classifier.isSealed -> Shape.Union
        isModel(classifier) && classifier.isData -> Shape.Navigable
        else -> Shape.Leaf
    }

    private fun unionOf(kClass: KClass<*>): UnionModel {
        val implementations = kClass.sealedSubclasses
        // Exact short-name match: `OpenAPIV31NotAReference` is not a reference.
        val nonReference = implementations.filter { impl ->
            impl.qualifiedName?.let(::shortName) != "Reference"
        }
        val singleValue = nonReference.singleOrNull()?.takeIf { it.isData }?.qualifiedName
        return UnionModel(
            qualifiedName = kClass.qualifiedName!!,
            implementations = implementations.mapNotNull { it.qualifiedName }.sorted(),
            singleValue = singleValue,
        )
    }

    private fun isModel(kClass: KClass<*>): Boolean {
        val qualifiedName = kClass.qualifiedName ?: return false
        val packageName = qualifiedName.substringBeforeLast('.', "")
        return packageName == PACKAGE && (kClass.isData || kClass.isSealed)
    }
}
