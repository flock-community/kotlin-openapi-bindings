package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

private const val PKG = "community.flock.kotlinx.openapi.bindings"

class DiscoveryTest {

    @Test
    fun `discovered set is exactly the pinned set`() {
        val names = Discovery.discover().map { it.simpleName }
        names.toSet() shouldBe EXPECTED_NAMES
    }

    @Test
    fun `discovers every supported version and its umbrella`() {
        val names = Discovery.discover().map { it.simpleName }
        names shouldContainAll listOf(
            "OpenAPIV2Model",
            "OpenAPIV20Model",
            "OpenAPIV3Model",
            "OpenAPIV30Model",
            "OpenAPIV31Model",
            "OpenAPIV32Model",
            "OpenAPIV31Operation",
            "OpenAPIV31Schema",
            "OpenAPIV31Components",
            "InfoObject",
            "Server",
            "TagObject",
        )
        names shouldNotContain "OpenAPIV31Callbacks" // non-data class: leaf
    }

    @Test
    fun `properties keep constructor order`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        model.properties.map { it.name }.take(3) shouldBe listOf("openapi", "jsonSchemaDialect", "webhooks")
    }

    @Test
    fun `both version umbrellas are recorded without properties`() {
        val types = Discovery.discover()

        val v3Umbrella = types.first { it.simpleName == "OpenAPIV3Model" }
        v3Umbrella.isSealed shouldBe true
        v3Umbrella.properties shouldBe emptyList()
        v3Umbrella.implementations shouldBe listOf(
            "$PKG.OpenAPIV30Model",
            "$PKG.OpenAPIV31Model",
            "$PKG.OpenAPIV32Model",
        )

        val v2Umbrella = types.first { it.simpleName == "OpenAPIV2Model" }
        v2Umbrella.isSealed shouldBe true
        v2Umbrella.properties shouldBe emptyList()
        v2Umbrella.implementations shouldBe listOf("$PKG.OpenAPIV20Model")
    }

    @Test
    fun `shared marker interfaces and unversioned supertypes are not discovered`() {
        val names = Discovery.discover().map { it.simpleName }
        listOf(
            "Schema",
            "Operation",
            "Components",
            "OpenAPIModel",
            "Reference",
            "BooleanValue",
            "OpenAPIV20Base",
        ).forEach { marker -> names shouldNotContain marker }
    }

    @Test
    fun `versions do not leak into each other through property targets or sealed implementations`() {
        val edges = crossVersionEdges(Discovery.discover())

        check(edges.isEmpty()) { "cross-version edges: ${edges.joinToString()}" }
    }

    @Test
    fun `leakage guard reports a v30 to v31 edge from a property target and from a sealed implementation`() {
        val leaking = listOf(
            // Property targets: a same-version edge and a shared edge pass, the v31 target leaks.
            ModelType(
                simpleName = "OpenAPIV30Model",
                qualifiedName = "$PKG.OpenAPIV30Model",
                isSealed = false,
                properties = listOf(
                    navigable("components", "$PKG.OpenAPIV30Components"),
                    navigable("info", "$PKG.InfoObject"),
                    navigable("paths", "$PKG.OpenAPIV31PathItem"),
                ),
                implementations = emptyList(),
            ),
            // Sealed implementations: the v30 one passes, the v31 one leaks.
            ModelType(
                simpleName = "OpenAPIV30ExampleOrReference",
                qualifiedName = "$PKG.OpenAPIV30ExampleOrReference",
                isSealed = true,
                properties = emptyList(),
                implementations = listOf("$PKG.OpenAPIV30Example", "$PKG.OpenAPIV31Reference"),
            ),
            // An umbrella spans every version by design and is never an owner.
            ModelType(
                simpleName = "OpenAPIV3Model",
                qualifiedName = "$PKG.OpenAPIV3Model",
                isSealed = true,
                properties = emptyList(),
                implementations = listOf("$PKG.OpenAPIV30Model", "$PKG.OpenAPIV31Model", "$PKG.OpenAPIV32Model"),
            ),
        )

        crossVersionEdges(leaking) shouldBe listOf(
            "OpenAPIV30Model -> OpenAPIV31PathItem",
            "OpenAPIV30ExampleOrReference -> OpenAPIV31Reference",
        )
    }

    @Test
    fun `same version or shared predicate rejects cross-version edges`() {
        sameVersionOrShared("OpenAPIV30Model", "OpenAPIV31Operation") shouldBe false
        sameVersionOrShared("OpenAPIV30Model", "OpenAPIV30Operation") shouldBe true
        sameVersionOrShared("OpenAPIV30Model", "InfoObject") shouldBe true
        sameVersionOrShared("InfoObject", "Server") shouldBe true
        sameVersionOrShared("InfoObject", "OpenAPIV31Schema") shouldBe false
        // A name without a version (the umbrellas) is never taken to share a version.
        sameVersionOrShared("OpenAPIV3Model", "OpenAPIV2Model") shouldBe false

        // Every version is checked against every other one: only identical versions match.
        val versions = listOf("OpenAPIV20", "OpenAPIV30", "OpenAPIV31", "OpenAPIV32")
        versions.forEach { ownerVersion ->
            versions.forEach { targetVersion ->
                val sameVersion = ownerVersion == targetVersion
                sameVersionOrShared("${ownerVersion}Model", "${targetVersion}Operation") shouldBe sameVersion
            }
        }
    }

    @Test
    fun `enums value classes and non-data classes are leaves and get no model type`() {
        val names = Discovery.discover().map { it.simpleName }
        names shouldNotContain "OpenAPIV31Type"
        names shouldNotContain "OpenAPIV31Style"
        names shouldNotContain "OpenAPIV31ParameterLocation"
        names shouldNotContain "OpenAPIV31SecuritySchemeType"
        names shouldNotContain "Path"
        names shouldNotContain "Ref"
        names shouldNotContain "StatusCode"
        names shouldNotContain "MediaType"
        names shouldNotContain "OpenAPIV31Callbacks"
        names shouldNotContain "OpenAPIV31Links"
    }

    @Test
    fun `discovers sealed unions and shared data classes reachable through containers`() {
        val names = Discovery.discover().map { it.simpleName }
        names shouldContainAll listOf(
            "OpenAPIV31SchemaOrReference",
            "OpenAPIV31ResponseOrReference",
            "OpenAPIV31PathItemOrReference",
            "OpenAPIV31CallbackOrReference",
            "OpenAPIV31TypeDefinition",
            "OpenAPIV31Reference",
            "OpenAPIV31Boolean",
            "OpenAPIV31SingleType",
            "OpenAPIV31TypeArray",
            "ServerVariableObject",
            "ContactObject",
            "LicenseObject",
            "XML",
        )
    }

    @Test
    fun `sealed implementations are sorted by qualified name and include non-data leaves`() {
        val callbackUnion = Discovery.discover().first { it.simpleName == "OpenAPIV31CallbackOrReference" }
        callbackUnion.isSealed shouldBe true
        callbackUnion.implementations shouldBe listOf("$PKG.OpenAPIV31Callbacks", "$PKG.OpenAPIV31Reference")
        callbackUnion.implementations shouldBe callbackUnion.implementations.sorted()
    }

    @Test
    fun `discover is sorted by simple name`() {
        val names = Discovery.discover().map { it.simpleName }
        names shouldBe names.sorted()
    }

    @Test
    fun `classifies leaf navigable and container properties`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        val byName = model.properties.associateBy { it.name }

        val openapi = byName.getValue("openapi")
        openapi.shape shouldBe Shape.Leaf
        openapi.printedType shouldBe "String"
        openapi.nullable shouldBe false
        openapi.container shouldBe null
        openapi.target shouldBe null

        val dialect = byName.getValue("jsonSchemaDialect")
        dialect.shape shouldBe Shape.Leaf
        dialect.nullable shouldBe true
        dialect.printedType shouldBe "String?"

        val info = byName.getValue("info")
        info.shape shouldBe Shape.Navigable
        info.target shouldBe "$PKG.InfoObject"
        info.nullable shouldBe false

        val components = byName.getValue("components")
        components.shape shouldBe Shape.Navigable
        components.target shouldBe "$PKG.OpenAPIV31Components"
        components.nullable shouldBe true

        val paths = byName.getValue("paths")
        paths.shape shouldBe Shape.Container
        paths.container shouldBe ContainerKind.MAP
        paths.keyPrintedType shouldBe "Path"
        paths.valuePrintedType shouldBe "OpenAPIV31PathItem"
        paths.printedType shouldBe "Map<Path, OpenAPIV31PathItem>?"
        paths.nullable shouldBe true

        val servers = byName.getValue("servers")
        servers.shape shouldBe Shape.Container
        servers.container shouldBe ContainerKind.LIST
        servers.keyPrintedType shouldBe null
        servers.valuePrintedType shouldBe "Server"

        val security = byName.getValue("security")
        security.shape shouldBe Shape.Container
        security.container shouldBe ContainerKind.LIST
        security.valuePrintedType shouldBe "Map<String, List<String>>"

        val xProperties = byName.getValue("xProperties")
        xProperties.shape shouldBe Shape.Container
        xProperties.container shouldBe ContainerKind.MAP
        xProperties.keyPrintedType shouldBe "String"
        xProperties.valuePrintedType shouldBe "JsonElement"
    }

    @Test
    fun `classifies union properties and enum leaves`() {
        val operation = Discovery.discover().first { it.simpleName == "OpenAPIV31Operation" }
        val byName = operation.properties.associateBy { it.name }

        val requestBody = byName.getValue("requestBody")
        requestBody.shape shouldBe Shape.Union
        requestBody.target shouldBe "$PKG.OpenAPIV31RequestBodyOrReference"
        requestBody.union!!.qualifiedName shouldBe "$PKG.OpenAPIV31RequestBodyOrReference"
        requestBody.nullable shouldBe true

        val responses = byName.getValue("responses")
        responses.shape shouldBe Shape.Container
        responses.container shouldBe ContainerKind.MAP
        responses.keyPrintedType shouldBe "StatusCode"
        responses.valuePrintedType shouldBe "OpenAPIV31ResponseOrReference"

        val deprecated = byName.getValue("deprecated")
        deprecated.shape shouldBe Shape.Leaf
        deprecated.printedType shouldBe "Boolean?"

        val parameter = Discovery.discover().first { it.simpleName == "OpenAPIV31Parameter" }
        val location = parameter.properties.first { it.name == "in" }
        location.shape shouldBe Shape.Leaf
        location.printedType shouldBe "OpenAPIV31ParameterLocation"
    }

    @Test
    fun `single value union narrows to the only non-reference data class`() {
        val mediaType = Discovery.discover().first { it.simpleName == "OpenAPIV31MediaType" }
        val schema = mediaType.properties.first { it.name == "schema" }
        schema.shape shouldBe Shape.Union
        schema.union!!.implementations shouldBe listOf("$PKG.OpenAPIV31Reference", "$PKG.OpenAPIV31Schema")
        schema.union!!.singleValue shouldBe "$PKG.OpenAPIV31Schema"
    }

    @Test
    fun `multi value unions have no single value`() {
        val schemaModel = Discovery.discover().first { it.simpleName == "OpenAPIV31Schema" }

        val type = schemaModel.properties.first { it.name == "type" }
        type.shape shouldBe Shape.Union
        type.union!!.implementations shouldBe listOf("$PKG.OpenAPIV31SingleType", "$PKG.OpenAPIV31TypeArray")
        type.union!!.singleValue shouldBe null

        val additionalProperties = schemaModel.properties.first { it.name == "additionalProperties" }
        additionalProperties.shape shouldBe Shape.Union
        additionalProperties.union!!.singleValue shouldBe null
        additionalProperties.union!!.implementations shouldBe listOf(
            "$PKG.OpenAPIV31Boolean",
            "$PKG.OpenAPIV31Reference",
            "$PKG.OpenAPIV31Schema",
        )
    }

    @Test
    fun `map of navigable element carries the element target`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        val paths = model.properties.first { it.name == "paths" }
        paths.shape shouldBe Shape.Container
        paths.target?.endsWith("OpenAPIV31PathItem") shouldBe true
        paths.union shouldBe null
        paths.valuePrintedType shouldBe "OpenAPIV31PathItem"
        paths.keyPrintedType shouldBe "Path"
    }

    @Test
    fun `map of union element carries the element union`() {
        val components = Discovery.discover().first { it.simpleName == "OpenAPIV31Components" }
        val schemas = components.properties.first { it.name == "schemas" }
        schemas.shape shouldBe Shape.Container
        schemas.target?.endsWith("OpenAPIV31SchemaOrReference") shouldBe true
        schemas.union shouldNotBe null
        schemas.union!!.singleValue?.endsWith("OpenAPIV31Schema") shouldBe true
        schemas.valuePrintedType shouldBe "OpenAPIV31SchemaOrReference"
    }

    @Test
    fun `container of union with a single non-data impl has no single value`() {
        val operation = Discovery.discover().first { it.simpleName == "OpenAPIV31Operation" }
        val callbacks = operation.properties.first { it.name == "callbacks" }
        callbacks.shape shouldBe Shape.Container
        callbacks.union shouldNotBe null
        // The only non-Reference impl (OpenAPIV31Callbacks) is not a data class.
        callbacks.union!!.singleValue shouldBe null
        callbacks.union!!.implementations shouldBe listOf("$PKG.OpenAPIV31Callbacks", "$PKG.OpenAPIV31Reference")
    }

    @Test
    fun `list of navigable element carries the element target`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        val servers = model.properties.first { it.name == "servers" }
        servers.shape shouldBe Shape.Container
        servers.target?.endsWith("Server") shouldBe true
        servers.union shouldBe null
    }

    @Test
    fun `marks properties creatable when a default value can be instantiated`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        model.properties.first { it.name == "paths" }.creatable shouldBe true
        model.properties.first { it.name == "components" }.creatable shouldBe true

        val operation = Discovery.discover().first { it.simpleName == "OpenAPIV31Operation" }
        operation.properties.first { it.name == "requestBody" }.creatable shouldBe true

        val schema = Discovery.discover().first { it.simpleName == "OpenAPIV31Schema" }
        schema.properties.first { it.name == "not" }.creatable shouldBe true
        schema.properties.first { it.name == "discriminator" }.creatable shouldBe false
        schema.properties.first { it.name == "additionalProperties" }.creatable shouldBe false
    }

    @Test
    fun `a map wrapper property is a navigable map`() {
        val response = Discovery.discover().first { it.simpleName == "OpenAPIV20Response" }
        val links = response.properties.first { it.name == "links" }

        links.shape shouldBe Shape.Container
        links.container shouldBe ContainerKind.MAP
        links.keyPrintedType shouldBe "String"
        links.valuePrintedType shouldBe "OpenAPIV20LinkOrReference"
        links.target?.endsWith("OpenAPIV20LinkOrReference") shouldBe true
        links.union!!.singleValue?.endsWith("OpenAPIV20Link") shouldBe true
        links.wrapper?.endsWith("OpenAPIV20Links") shouldBe true
    }

    @Test
    fun `container of leaf elements carries no model info`() {
        val model = Discovery.discover().first { it.simpleName == "OpenAPIV31Model" }
        val security = model.properties.first { it.name == "security" }
        security.shape shouldBe Shape.Container
        security.target shouldBe null
        security.union shouldBe null

        val xProperties = model.properties.first { it.name == "xProperties" }
        xProperties.shape shouldBe Shape.Container
        xProperties.target shouldBe null
        xProperties.union shouldBe null
    }

    /**
     * The exact discovered set, derived from a real run (130 types): 8 shared
     * data classes, 22 v20 types (14 data + 8 reachable sealed unions), 32 v30
     * types, 33 v31 types, 33 v32 types, and the two version umbrellas.
     */
    private companion object {
        val EXPECTED_NAMES: Set<String> = setOf(
            // Shared (8)
            "ContactObject", "ExternalDocumentation", "InfoObject", "LicenseObject",
            "Server", "ServerVariableObject", "TagObject", "XML",
            // v2.0 (22)
            "OpenAPIV20Boolean", "OpenAPIV20CallbackOrReference", "OpenAPIV20EncodingProperty",
            "OpenAPIV20Header", "OpenAPIV20HeaderOrReference", "OpenAPIV20Link",
            "OpenAPIV20LinkOrReference", "OpenAPIV20MediaType",
            "OpenAPIV20Model", "OpenAPIV20Operation", "OpenAPIV20Parameter",
            "OpenAPIV20ParameterOrReference", "OpenAPIV20PathItem", "OpenAPIV20Reference",
            "OpenAPIV20RequestBody", "OpenAPIV20RequestBodyOrReference", "OpenAPIV20Response",
            "OpenAPIV20ResponseOrReference", "OpenAPIV20Schema", "OpenAPIV20SchemaOrReference",
            "OpenAPIV20SchemaOrReferenceOrBoolean", "OpenAPIV20SecurityScheme",
            // v2 umbrella (1)
            "OpenAPIV2Model",
            // v3.0 (32)
            "OpenAPIV30Boolean", "OpenAPIV30CallbackOrReference", "OpenAPIV30Components",
            "OpenAPIV30Discriminator", "OpenAPIV30EncodingProperty", "OpenAPIV30Example",
            "OpenAPIV30ExampleOrReference", "OpenAPIV30Header", "OpenAPIV30HeaderOrReference",
            "OpenAPIV30Link", "OpenAPIV30LinkOrReference", "OpenAPIV30MediaType",
            "OpenAPIV30Model", "OpenAPIV30OAuthFlow", "OpenAPIV30OAuthFlows",
            "OpenAPIV30Operation", "OpenAPIV30Parameter", "OpenAPIV30ParameterOrReference",
            "OpenAPIV30PathItem", "OpenAPIV30Reference", "OpenAPIV30RequestBody",
            "OpenAPIV30RequestBodyOrReference", "OpenAPIV30Response",
            "OpenAPIV30ResponseOrReference", "OpenAPIV30Schema", "OpenAPIV30SchemaOrReference",
            "OpenAPIV30SchemaOrReferenceOrBoolean", "OpenAPIV30SecurityScheme",
            "OpenAPIV30SecuritySchemeOrReference", "OpenAPIV30SingleType",
            "OpenAPIV30TypeArray", "OpenAPIV30TypeDefinition",
            // v3.1 (33)
            "OpenAPIV31Boolean", "OpenAPIV31CallbackOrReference", "OpenAPIV31Components",
            "OpenAPIV31Discriminator", "OpenAPIV31EncodingProperty", "OpenAPIV31Example",
            "OpenAPIV31ExampleOrReference", "OpenAPIV31Header", "OpenAPIV31HeaderOrReference",
            "OpenAPIV31Link", "OpenAPIV31LinkOrReference", "OpenAPIV31MediaType",
            "OpenAPIV31Model", "OpenAPIV31OAuthFlow", "OpenAPIV31OAuthFlows",
            "OpenAPIV31Operation", "OpenAPIV31Parameter", "OpenAPIV31ParameterOrReference",
            "OpenAPIV31PathItem", "OpenAPIV31PathItemOrReference", "OpenAPIV31Reference",
            "OpenAPIV31RequestBody", "OpenAPIV31RequestBodyOrReference", "OpenAPIV31Response",
            "OpenAPIV31ResponseOrReference", "OpenAPIV31Schema", "OpenAPIV31SchemaOrReference",
            "OpenAPIV31SchemaOrReferenceOrBoolean", "OpenAPIV31SecurityScheme",
            "OpenAPIV31SecuritySchemeOrReference", "OpenAPIV31SingleType",
            "OpenAPIV31TypeArray", "OpenAPIV31TypeDefinition",
            // v3.2 (34)
            "OpenAPIV32Boolean", "OpenAPIV32CallbackOrReference", "OpenAPIV32Components",
            "OpenAPIV32Discriminator", "OpenAPIV32EncodingProperty", "OpenAPIV32Example",
            "OpenAPIV32ExampleOrReference", "OpenAPIV32Header", "OpenAPIV32HeaderOrReference",
            "OpenAPIV32Link", "OpenAPIV32LinkOrReference", "OpenAPIV32MediaType",
            "OpenAPIV32MediaTypeOrReference",
            "OpenAPIV32Model", "OpenAPIV32OAuthFlow", "OpenAPIV32OAuthFlows",
            "OpenAPIV32Operation", "OpenAPIV32Parameter", "OpenAPIV32ParameterOrReference",
            "OpenAPIV32PathItem", "OpenAPIV32PathItemOrReference", "OpenAPIV32Reference",
            "OpenAPIV32RequestBody", "OpenAPIV32RequestBodyOrReference", "OpenAPIV32Response",
            "OpenAPIV32ResponseOrReference", "OpenAPIV32Schema", "OpenAPIV32SchemaOrReference",
            "OpenAPIV32SchemaOrReferenceOrBoolean", "OpenAPIV32SecurityScheme",
            "OpenAPIV32SecuritySchemeOrReference", "OpenAPIV32SingleType",
            "OpenAPIV32TypeArray", "OpenAPIV32TypeDefinition",
            // v3 umbrella (1)
            "OpenAPIV3Model",
        )
    }
}

/** A [Shape.Navigable] property whose model [target] is a qualified name, as discovery records it. */
private fun navigable(name: String, target: String) = PropertyModel(
    name = name,
    printedType = target.substringAfterLast('.'),
    nullable = false,
    shape = Shape.Navigable,
    container = null,
    keyPrintedType = null,
    valuePrintedType = null,
    target = target,
    union = null,
)

/** Data classes used by every OpenAPI version. They may only reference each other. */
private val SHARED_TYPES = setOf(
    "InfoObject",
    "Server",
    "ServerVariableObject",
    "TagObject",
    "ExternalDocumentation",
    "ContactObject",
    "LicenseObject",
    "XML",
)

/** Sealed interfaces with one implementation per version: they span all versions by design. */
private val UMBRELLAS = setOf("OpenAPIV3Model", "OpenAPIV2Model")

/**
 * Whether [owner] may reference [target], both simple names. A shared target is
 * always allowed. Otherwise both names must carry the same version prefix, so
 * a shared type (which has no version) can only reference other shared types,
 * `OpenAPIV30Model` accepts `OpenAPIV30Operation` but rejects
 * `OpenAPIV31Operation`, and a name without a version is never compatible.
 */
internal fun sameVersionOrShared(owner: String, target: String): Boolean {
    if (target in SHARED_TYPES) return true
    val ownerVersion = VERSION_PREFIXES.firstOrNull { owner.startsWith(it) }
    val targetVersion = VERSION_PREFIXES.firstOrNull { target.startsWith(it) }
    return ownerVersion != null && ownerVersion == targetVersion
}

/**
 * Every property target and sealed implementation of the non-umbrella [types]
 * that [sameVersionOrShared] rejects, as `Owner -> Target` simple names.
 */
internal fun crossVersionEdges(types: List<ModelType>): List<String> = types
    .filter { it.simpleName !in UMBRELLAS }
    .flatMap { owner ->
        (owner.properties.mapNotNull { it.target } + owner.implementations)
            .filterNot { sameVersionOrShared(owner.simpleName, it.substringAfterLast('.')) }
            .map { "${owner.simpleName} -> ${it.substringAfterLast('.')}" }
    }
