package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class SharedDiscoveryTest {

    private val types = SharedDiscovery.discover()

    private fun type(simpleName: String): SharedType = types.first { it.simpleName == simpleName }

    @Test
    fun `discovers the shared families and marker unions only`() {
        types.map { it.simpleName }.toSet() shouldBe setOf(
            "BooleanValue", "Components", "EncodingProperty", "Header", "HeaderOrReference",
            "Link", "LinkOrReference", "MediaTypeObject", "MediaTypeObjectOrReference",
            "OpenAPIModel", "OpenAPIV2Model",
            "OpenAPIV3Model", "Operation", "Parameter", "ParameterOrReference", "PathItem",
            "PathItemOrReference", "Reference", "RequestBody", "RequestBodyOrReference",
            "Response", "ResponseOrReference", "Schema", "SchemaOrReference",
            "SchemaOrReferenceOrBoolean", "SecurityScheme", "SecuritySchemeOrReference",
        )
    }

    @Test
    fun `roots split shared common fields from version family fields`() {
        val common = type("OpenAPIModel")
        common.isRoot shouldBe true
        common.properties.map { it.name } shouldContainAll listOf(
            "info",
            "paths",
            "security",
            "tags",
            "externalDocs",
            "xProperties",
        )
        common.properties.map { it.name } shouldNotContain "components"
        common.properties.map { it.name } shouldNotContain "basePath"
        common.implementations shouldBe listOf(
            "OpenAPIV20Model",
            "OpenAPIV30Model",
            "OpenAPIV31Model",
            "OpenAPIV32Model",
        )

        val v3 = type("OpenAPIV3Model")
        v3.isRoot shouldBe true
        v3.properties.map { it.name } shouldContainAll listOf(
            "openapi",
            "servers",
            "components",
            "jsonSchemaDialect",
            "webhooks",
        )
        v3.properties.map { it.name } shouldNotContain "info"
        v3.implementations shouldBe listOf("OpenAPIV30Model", "OpenAPIV31Model", "OpenAPIV32Model")

        val v2 = type("OpenAPIV2Model")
        v2.isRoot shouldBe true
        v2.properties.map { it.name } shouldContainAll listOf(
            "swagger",
            "basePath",
            "definitions",
            "securityDefinitions",
        )
        v2.properties.map { it.name } shouldNotContain "paths"
        v2.implementations shouldBe listOf("OpenAPIV20Model")
    }

    @Test
    fun `normalizes containers and unions onto shared families`() {
        val schema = type("Schema").properties.associateBy { it.name }

        schema.getValue("properties").type shouldBe SharedValueType.Container(
            kind = ContainerKind.MAP,
            keyType = "String",
            valueType = "SchemaOrReference",
            target = "SchemaOrReference",
            isUnion = true,
            unionSingle = "Schema",
        )
        schema.getValue("additionalProperties").type shouldBe SharedValueType.Union(
            target = "SchemaOrReferenceOrBoolean",
            singleValue = null,
            hasReference = true,
        )
        schema.getValue("items").type shouldBe SharedValueType.Union(
            target = "SchemaOrReference",
            singleValue = "Schema",
            hasReference = true,
        )
        schema.getValue("items").variants.map { it.owner } shouldBe listOf(
            "OpenAPIV20Schema",
            "OpenAPIV30Schema",
            "OpenAPIV31Schema",
            "OpenAPIV32Schema",
        )

        val pathItem = type("PathItem").properties.associateBy { it.name }
        pathItem.getValue("get").type shouldBe SharedValueType.Navigable("Operation")
        pathItem.getValue("query").variants.map { it.owner } shouldBe listOf("OpenAPIV32PathItem")
        pathItem.getValue("query").type shouldBe SharedValueType.Navigable("Operation")

        val mediaType = type("MediaTypeObject").properties.associateBy { it.name }
        mediaType.getValue("itemSchema").variants.map { it.owner } shouldBe listOf("OpenAPIV32MediaType")
        mediaType.getValue("itemSchema").type shouldBe SharedValueType.Union(
            target = "SchemaOrReference",
            singleValue = "Schema",
            hasReference = true,
        )
        mediaType.getValue("itemEncoding").type shouldBe SharedValueType.Navigable("EncodingProperty")
        mediaType.getValue("prefixEncoding").type shouldBe SharedValueType.Container(
            kind = ContainerKind.LIST,
            keyType = null,
            valueType = "EncodingProperty",
            target = "EncodingProperty",
            isUnion = false,
            unionSingle = null,
        )

        val mediaTypeOrReference = SharedValueType.Container(
            kind = ContainerKind.MAP,
            keyType = "MediaType",
            valueType = "MediaTypeObjectOrReference",
            target = "MediaTypeObjectOrReference",
            isUnion = true,
            unionSingle = "MediaTypeObject",
        )
        // 2.0-3.1 content maps hold MediaTypeObject, 3.2 also allows a $ref: the
        // shared property widens to the union instead of dropping out.
        type("RequestBody").properties.single { it.name == "content" }.let { content ->
            content.type shouldBe mediaTypeOrReference
            content.variants.map { it.owner } shouldBe listOf(
                "OpenAPIV20RequestBody",
                "OpenAPIV30RequestBody",
                "OpenAPIV31RequestBody",
                "OpenAPIV32RequestBody",
            )
        }
        listOf("Response", "Header", "Parameter").forEach { family ->
            type(family).properties.single { it.name == "content" }.type shouldBe mediaTypeOrReference
        }
        type("Components").properties.single { it.name == "mediaTypes" }.let { mediaTypes ->
            mediaTypes.type shouldBe mediaTypeOrReference.copy(keyType = "String")
            mediaTypes.variants.map { it.owner } shouldBe listOf("OpenAPIV32Components")
        }
        type("MediaTypeObjectOrReference").unionTargets shouldBe listOf("MediaTypeObject", "Reference")

        val encoding = type("EncodingProperty").properties.associateBy { it.name }
        listOf("encoding", "prefixEncoding", "itemEncoding").forEach { name ->
            encoding.getValue(name).variants.map { it.owner } shouldBe listOf("OpenAPIV32EncodingProperty")
        }

        val response = type("Response").properties.associateBy { it.name }
        response.getValue("links").type shouldBe SharedValueType.Container(
            kind = ContainerKind.MAP,
            keyType = "String",
            valueType = "LinkOrReference",
            target = "LinkOrReference",
            isUnion = true,
            unionSingle = "Link",
        )
        response.getValue("content").variants.map { it.owner } shouldBe listOf(
            "OpenAPIV30Response",
            "OpenAPIV31Response",
            "OpenAPIV32Response",
        )
    }

    @Test
    fun `unify widens a family container to its single-valued union only`() {
        val plain = SharedValueType.Container(ContainerKind.MAP, "MediaType", "MediaTypeObject", "MediaTypeObject")
        val union = SharedValueType.Container(
            ContainerKind.MAP,
            "MediaType",
            "MediaTypeObjectOrReference",
            "MediaTypeObjectOrReference",
            isUnion = true,
            unionSingle = "MediaTypeObject",
        )
        SharedDiscovery.unify(listOf(plain, plain)) shouldBe plain
        SharedDiscovery.unify(listOf(plain, union, plain)) shouldBe union
        // A different key, container kind or element family still conflicts.
        SharedDiscovery.unify(listOf(plain.copy(keyType = "String"), union)) shouldBe null
        SharedDiscovery.unify(listOf(plain.copy(kind = ContainerKind.LIST, keyType = null), union)) shouldBe null
        SharedDiscovery.unify(listOf(plain.copy(valueType = "Schema", target = "Schema"), union)) shouldBe null
        SharedDiscovery.unify(listOf(SharedValueType.Navigable("MediaTypeObject"), union)) shouldBe null
    }

    @Test
    fun `omits conflicting or unshared property types from the shared layer`() {
        val schema = type("Schema").properties.map { it.name }

        schema shouldNotContain "type"
        schema shouldNotContain "exclusiveMinimum"
        schema shouldNotContain "exclusiveMaximum"
        schema shouldNotContain "discriminator"
        schema shouldContain "nullable"

        type("SecurityScheme").properties.map { it.name } shouldNotContain "type"
        type("SecurityScheme").properties.map { it.name } shouldNotContain "flows"
        type("Parameter").properties.map { it.name } shouldNotContain "in"
        type("Components").properties.map { it.name } shouldNotContain "examples"
        type("Operation").properties.map { it.name } shouldNotContain "callbacks"
        type("Components").properties.map { it.name } shouldContain "pathItems"
        type("Components").properties.first { it.name == "pathItems" }.variants.map { it.owner } shouldBe
            listOf("OpenAPIV31Components", "OpenAPIV32Components")
    }

    @Test
    fun `marker unions have targets and no properties`() {
        val schemaOrReference = type("SchemaOrReference")
        schemaOrReference.isUnion shouldBe true
        schemaOrReference.properties.shouldBeEmpty()
        schemaOrReference.unionTargets shouldBe listOf("Reference", "Schema")

        type("SchemaOrReferenceOrBoolean").unionTargets shouldBe listOf("BooleanValue", "Reference", "Schema")
        type("RequestBodyOrReference").unionTargets shouldBe listOf("Reference", "RequestBody")
        type("PathItemOrReference").unionTargets shouldBe listOf("PathItem", "Reference")
        types.map { it.simpleName } shouldNotContain "ExampleOrReference"
        types.map { it.simpleName } shouldNotContain "CallbackOrReference"
    }

    @Test
    fun `nullable fields present on only one version keep their nullability`() {
        val nullable = type("Schema").properties.first { it.name == "nullable" }
        nullable.type shouldBe SharedValueType.Leaf("Boolean")
        nullable.nullable shouldBe true
        nullable.supportedByAll shouldBe false
        nullable.creatableAny shouldBe false
    }
}
