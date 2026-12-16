package community.flock.kotlinx.openapi.bindings.generator

import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.full.isSuperclassOf

/**
 * Discovers the shared model interfaces and normalizes the versioned concrete
 * classes onto them.
 *
 * A shared family is a sealed interface in the bindings package whose name is
 * not version-prefixed and not `OpenAPISpecification`: the model families
 * (`OpenAPIModel`, `PathItem`, `Schema`, ...), the version umbrellas
 * (`OpenAPIV3Model`, `OpenAPIV2Model`) and the marker unions
 * (`SchemaOrReference`, ...). Concrete version classes are grouped by the most
 * specific family they implement. Properties are normalized to the shared
 * family type. Properties whose concrete type differs across versions (for
 * example `Schema.type` or `exclusiveMinimum`), that reference an incomplete
 * shared union (`ExampleOrReference`, `CallbackOrReference`) or that has no
 * shared family (`Discriminator`, `OAuthFlows`, ...) are omitted from the
 * shared layer; [HybridGenerator] emits those as concrete specifics instead.
 */
object SharedDiscovery {

    private const val PACKAGE = "community.flock.kotlinx.openapi.bindings"

    private val ROOT_FAMILIES = setOf("OpenAPIModel", "OpenAPIV3Model", "OpenAPIV2Model")

    internal val SHARED_DATA = setOf(
        "InfoObject",
        "Server",
        "ServerVariableObject",
        "TagObject",
        "ExternalDocumentation",
        "ContactObject",
        "LicenseObject",
        "XML",
    )

    private data class UnionMeta(
        val families: List<String>,
        val single: String?,
        val hasReference: Boolean,
        val complete: Boolean,
    )

    private data class InterfaceInfo(
        val kClass: KClass<*>,
        val simpleName: String,
        val qualifiedName: String,
        val isMarker: Boolean,
        val declaredProperties: Set<String>,
        val dataImplementations: List<ModelType>,
        val implementationNames: List<String>,
        val unionMeta: UnionMeta?,
    )

    fun discover(): List<SharedType> {
        val discovered = Discovery.discover()
        val discoveredByQualified = discovered.associateBy { it.qualifiedName }

        val allKClasses = discovered.mapNotNull { type ->
            runCatching { Class.forName(type.qualifiedName).kotlin }.getOrNull()
        }
        val sharedKClasses = linkedMapOf<String, KClass<*>>()
        allKClasses.forEach { kClass ->
            allSupertypes(kClass).forEach superLoop@{ supertype ->
                val qualifiedName = supertype.qualifiedName ?: return@superLoop
                val simpleName = supertype.simpleName ?: return@superLoop
                if (qualifiedName.substringBeforeLast('.', "") != PACKAGE) return@superLoop
                if (!supertype.isSealed || simpleName == "OpenAPISpecification") return@superLoop
                if (VERSION_PREFIXES.any { simpleName.startsWith(it) }) return@superLoop
                sharedKClasses.putIfAbsent(qualifiedName, supertype)
            }
        }
        val sortedShared = sharedKClasses.values.sortedBy { it.simpleName!! }

        val declaredPropertiesByQualified: Map<String, Set<String>> = sortedShared.associate { kClass ->
            kClass.qualifiedName!! to kClass.declaredMemberProperties.map { it.name }.toSet()
        }
        val sharedWithProps = sortedShared.filter { declaredPropertiesByQualified[it.qualifiedName]!!.isNotEmpty() }
        val sharedWithPropsQualified = sharedWithProps.mapNotNull { it.qualifiedName }.toSet()

        fun familyOf(kClass: KClass<*>): KClass<*>? {
            val candidates = allSupertypes(kClass)
                .filter { it.qualifiedName in sharedWithPropsQualified }
                .distinctBy { it.qualifiedName }
            if (candidates.isEmpty()) return null
            return candidates.sortedBy { candidate ->
                candidates.count { other -> other != candidate && candidate.isSuperclassOf(other) }
            }.first()
        }

        // Markers first: their leaf families drive union narrowing and auto-narrowing.
        val unionMetaBySimple = linkedMapOf<String, UnionMeta>()
        sortedShared.filter { declaredPropertiesByQualified[it.qualifiedName]!!.isEmpty() }.forEach { marker ->
            val leaves = sealedLeaves(marker)
            val familiesByLeaf: List<String?> = leaves.map { leaf ->
                if (leaf.simpleName in SHARED_DATA) leaf.simpleName else familyOf(leaf)?.simpleName
            }
            val distinct = familiesByLeaf.filterNotNull().distinct().sorted()
            val hasReference = "Reference" in distinct
            val nonReferenceFamilies = leaves.indices
                .filter { index -> familiesByLeaf[index] != "Reference" }
                .map { index -> familiesByLeaf[index] }
            val single = if (
                nonReferenceFamilies.isNotEmpty() &&
                nonReferenceFamilies.all { it != null } &&
                nonReferenceFamilies.filterNotNull().distinct().size == 1
            ) {
                nonReferenceFamilies.filterNotNull().distinct().single()
            } else {
                null
            }
            unionMetaBySimple[marker.simpleName!!] = UnionMeta(
                families = distinct,
                single = single,
                hasReference = hasReference,
                complete = familiesByLeaf.all { it != null },
            )
        }

        fun sharedUnionName(qualifiedName: String): String? {
            val simple = qualifiedName.substringAfterLast('.')
            if (simple in unionMetaBySimple) return simple
            val kClass = runCatching { Class.forName(qualifiedName).kotlin }.getOrNull() ?: return null
            return allSupertypes(kClass).firstOrNull { it.simpleName in unionMetaBySimple }?.simpleName
        }

        fun sharedTargetName(qualifiedName: String): String? {
            val simple = qualifiedName.substringAfterLast('.')
            if (simple in SHARED_DATA) return simple
            if (simple in sharedWithPropsQualified.map { it.substringAfterLast('.') }) return simple
            val kClass = runCatching { Class.forName(qualifiedName).kotlin }.getOrNull() ?: return null
            return familyOf(kClass)?.simpleName
        }

        fun normalize(property: PropertyModel): SharedValueType? {
            return when (property.shape) {
                Shape.Leaf -> SharedValueType.Leaf(property.printedType.removeSuffix("?"))
                Shape.Navigable ->
                    property.target
                        ?.let(::sharedTargetName)
                        ?.let(SharedValueType::Navigable)
                Shape.Union -> {
                    val unionName = property.target?.let(::sharedUnionName) ?: return null
                    val meta = unionMetaBySimple[unionName] ?: return null
                    if (!meta.complete) return null
                    SharedValueType.Union(unionName, meta.single, meta.hasReference)
                }
                Shape.Container -> {
                    val kind = property.container ?: return null
                    val targetQualified = property.target
                    val valueType: String
                    var target: String? = null
                    var isUnion = false
                    var unionSingle: String? = null
                    if (targetQualified != null) {
                        val unionName = if (property.union != null) sharedUnionName(targetQualified) else null
                        if (unionName != null) {
                            val meta = unionMetaBySimple.getValue(unionName)
                            if (!meta.complete) return null
                            valueType = unionName
                            target = unionName
                            isUnion = true
                            unionSingle = meta.single
                        } else {
                            val shared = sharedTargetName(targetQualified) ?: return null
                            valueType = shared
                            target = shared
                        }
                    } else {
                        valueType = property.valuePrintedType ?: return null
                    }
                    SharedValueType.Container(
                        kind = kind,
                        keyType = property.keyPrintedType,
                        valueType = valueType,
                        target = target,
                        isUnion = isUnion,
                        unionSingle = unionSingle,
                    )
                }
            }
        }

        val infoBySimple = sortedShared.associate { kClass ->
            val simpleName = kClass.simpleName!!
            val declared = declaredPropertiesByQualified.getValue(kClass.qualifiedName!!)
            val dataLeaves = sealedLeaves(kClass)
                .filter { it.isData }
                .mapNotNull { leaf -> leaf.qualifiedName?.let(discoveredByQualified::get) }
                .sortedBy { it.simpleName }
            val info = InterfaceInfo(
                kClass = kClass,
                simpleName = simpleName,
                qualifiedName = kClass.qualifiedName!!,
                isMarker = declared.isEmpty(),
                declaredProperties = declared,
                dataImplementations = dataLeaves,
                implementationNames = dataLeaves.map { it.simpleName },
                unionMeta = unionMetaBySimple[simpleName],
            )
            simpleName to info
        }

        val ownerProperties = linkedMapOf<String, LinkedHashMap<String, MutableList<SharedVariant>>>()
        val failedProperties = mutableSetOf<String>()

        val concreteTypes = discovered
            .filter { !it.isSealed }
            .sortedBy { it.simpleName }

        concreteTypes.forEach concreteLoop@{ type ->
            val kClass = runCatching { Class.forName(type.qualifiedName).kotlin }.getOrNull() ?: return@concreteLoop
            if (!kClass.isData) return@concreteLoop
            val candidates = allSupertypes(kClass)
                .filter { it.qualifiedName in sharedWithPropsQualified }
                .distinctBy { it.qualifiedName }
            val orderedCandidates = candidates.sortedBy { candidate ->
                candidates.count { other -> other != candidate && candidate.isSuperclassOf(other) }
            }
            if (candidates.isEmpty()) return@concreteLoop
            val mostSpecific = familyOf(kClass) ?: return@concreteLoop

            type.properties.forEach propLoop@{ property ->
                val ownerClass = orderedCandidates
                    .firstOrNull { property.name in declaredPropertiesByQualified.getValue(it.qualifiedName!!) }
                    ?: mostSpecific
                val owner = ownerClass.simpleName!!
                val key = "$owner.${property.name}"
                val normalized = normalize(property)
                if (normalized == null) {
                    failedProperties += key
                    return@propLoop
                }
                ownerProperties
                    .getOrPut(owner) { linkedMapOf() }
                    .getOrPut(property.name) { mutableListOf() }
                    .add(SharedVariant(owner = type.simpleName, ownerQualified = type.qualifiedName, property = property))
            }
        }

        return infoBySimple.values
            .sortedBy { it.simpleName }
            .mapNotNull { info ->
                if (info.isMarker) {
                    val meta = info.unionMeta ?: UnionMeta(emptyList(), null, false, true)
                    if (!meta.complete) return@mapNotNull null
                    SharedType(
                        simpleName = info.simpleName,
                        qualifiedName = info.qualifiedName,
                        isUnion = true,
                        isRoot = false,
                        implementations = info.implementationNames,
                        properties = emptyList(),
                        unionTargets = meta.families.sorted(),
                    )
                } else {
                    val declaredNullable = info.kClass.declaredMemberProperties.associate { it.name to it.returnType.isMarkedNullable }
                    val properties = ownerProperties[info.simpleName].orEmpty().mapNotNull propsLoop@{ (name, variants) ->
                        val key = "${info.simpleName}.$name"
                        if (key in failedProperties) return@propsLoop null
                        val normalized = variants.map { normalize(it.property) }
                        if (normalized.any { it == null }) return@propsLoop null
                        val valueType = unify(normalized.filterNotNull()) ?: return@propsLoop null
                        val nullable = variants.any { it.property.nullable } || declaredNullable[name] == true
                        val creatable = when (valueType) {
                            is SharedValueType.Leaf -> false
                            is SharedValueType.Container -> true
                            is SharedValueType.Navigable -> variants.any { it.property.creatable }
                            is SharedValueType.Union -> valueType.singleValue != null && variants.any { it.property.creatable }
                        }
                        SharedProperty(
                            name = name,
                            type = valueType,
                            nullable = nullable,
                            variants = variants.sortedBy { it.owner },
                            implementations = info.implementationNames,
                            creatableAny = creatable,
                        )
                    }
                    SharedType(
                        simpleName = info.simpleName,
                        qualifiedName = info.qualifiedName,
                        isUnion = false,
                        isRoot = info.simpleName in ROOT_FAMILIES,
                        implementations = info.implementationNames,
                        properties = properties,
                        unionTargets = emptyList(),
                    )
                }
            }
    }

    /**
     * The single shared type that all variants of a property agree on, or
     * `null` when they conflict.
     *
     * One widening is allowed: containers whose element is the family `F` in
     * some versions and a union `U` with single value `F` in others widen to
     * `U`. OpenAPI 3.2 content maps hold a Media Type Object or a `$ref`, while
     * 2.0-3.1 hold only a Media Type Object, so `content` stays a shared
     * property; element blocks still narrow to `F`, and a `$ref` element misses
     * with `IsReference`.
     */
    internal fun unify(types: List<SharedValueType>): SharedValueType? {
        val distinct = types.distinctBy { it.canonical }
        if (distinct.size <= 1) return distinct.singleOrNull()
        val containers = distinct.filterIsInstance<SharedValueType.Container>()
        if (containers.size != distinct.size) return null
        val union = containers.filter { it.isUnion }.singleOrNull() ?: return null
        val single = union.unionSingle ?: return null
        val widens = containers.all { container ->
            container == union ||
                (
                    !container.isUnion &&
                        container.kind == union.kind &&
                        container.keyType == union.keyType &&
                        container.target == single
                    )
        }
        return union.takeIf { widens }
    }

    private fun allSupertypes(kClass: KClass<*>): List<KClass<*>> {
        val seen = linkedMapOf<String, KClass<*>>()
        fun visit(type: KType) {
            val classifier = type.classifier as? KClass<*> ?: return
            val qualifiedName = classifier.qualifiedName ?: return
            if (seen.containsKey(qualifiedName)) return
            seen[qualifiedName] = classifier
            classifier.supertypes.forEach(::visit)
        }
        kClass.supertypes.forEach(::visit)
        return seen.values.toList()
    }

    private fun sealedLeaves(kClass: KClass<*>): List<KClass<*>> {
        val result = mutableListOf<KClass<*>>()
        fun visit(current: KClass<*>) {
            if (current.isSealed) {
                current.sealedSubclasses.forEach(::visit)
            } else {
                result += current
            }
        }
        visit(kClass)
        return result
    }
}
