package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test

private const val PKG = "community.flock.kotlinx.openapi.bindings"

class UnionEmitterTest {

    private fun prop(
        name: String,
        printedType: String,
        nullable: Boolean,
        shape: Shape,
        container: ContainerKind? = null,
        keyPrintedType: String? = null,
        valuePrintedType: String? = null,
        target: String? = null,
        union: UnionModel? = null,
        creatable: Boolean = false,
    ) = PropertyModel(
        name = name,
        printedType = printedType,
        nullable = nullable,
        shape = shape,
        container = container,
        keyPrintedType = keyPrintedType,
        valuePrintedType = valuePrintedType,
        target = target,
        union = union,
        creatable = creatable,
    )

    private fun model(
        simpleName: String,
        properties: List<PropertyModel>,
        isSealed: Boolean = false,
        implementations: List<String> = emptyList(),
    ) = ModelType(
        simpleName = simpleName,
        qualifiedName = "$PKG.$simpleName",
        isSealed = isSealed,
        properties = properties,
        implementations = implementations,
    )

    private fun tempDir() = createTempDirectory("union-emitter-test").toFile()

    private fun emit(type: ModelType): String {
        val dir = tempDir()
        Emitter.emit(listOf(type), dir)
        return File(dir, "${type.simpleName}Cursors.kt").readText()
    }

    private val requestBodyUnion = UnionModel(
        qualifiedName = "$PKG.OpenAPIV31RequestBodyOrReference",
        implementations = listOf("$PKG.OpenAPIV31Reference", "$PKG.OpenAPIV31RequestBody"),
        singleValue = "$PKG.OpenAPIV31RequestBody",
    )

    private val schemaUnion = UnionModel(
        qualifiedName = "$PKG.OpenAPIV31SchemaOrReference",
        implementations = listOf("$PKG.OpenAPIV31Reference", "$PKG.OpenAPIV31Schema"),
        singleValue = "$PKG.OpenAPIV31Schema",
    )

    // The only non-Reference implementation (OpenAPIV31Callbacks) is not a data class.
    private val callbackUnion = UnionModel(
        qualifiedName = "$PKG.OpenAPIV31CallbackOrReference",
        implementations = listOf("$PKG.OpenAPIV31Callbacks", "$PKG.OpenAPIV31Reference"),
        singleValue = null,
    )

    private val typeDefinitionUnion = UnionModel(
        qualifiedName = "$PKG.OpenAPIV31TypeDefinition",
        implementations = listOf("$PKG.OpenAPIV31SingleType", "$PKG.OpenAPIV31TypeArray"),
        singleValue = null,
    )

    @Test
    fun `auto-narrows a single-value union property and adds orNull`() {
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop(
                        "requestBody",
                        "OpenAPIV31RequestBodyOrReference?",
                        nullable = true,
                        shape = Shape.Union,
                        target = "$PKG.OpenAPIV31RequestBodyOrReference",
                        union = requestBodyUnion,
                    ),
                ),
            ),
        )

        text shouldContain """propertyOps<OpenAPIV31Operation, OpenAPIV31Operation>({ it.requestBody }, { p, v -> p.copy(requestBody = v as OpenAPIV31RequestBodyOrReference?) })"""
        text shouldContain "val Cursor<OpenAPIV31Operation>.requestBody: Cursor<OpenAPIV31RequestBody>"
        text shouldContain """focusProperty<OpenAPIV31Operation, OpenAPIV31RequestBody>(".requestBody", openAPIV31OperationRequestBodyOps) { it as? OpenAPIV31RequestBody }"""
        text shouldContain "var Cursor<OpenAPIV31Operation>.requestBodyOrNull: OpenAPIV31RequestBodyOrReference?"
        text shouldNotContain "requestBodyOrCreate"
    }

    @Test
    fun `emits a plain union property when the single non-reference value is not data`() {
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop(
                        "callback",
                        "OpenAPIV31CallbackOrReference?",
                        nullable = true,
                        shape = Shape.Union,
                        target = "$PKG.OpenAPIV31CallbackOrReference",
                        union = callbackUnion,
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Operation>.callback: Cursor<OpenAPIV31CallbackOrReference>"
        text shouldContain """focusProperty<OpenAPIV31Operation, OpenAPIV31CallbackOrReference>(".callback", openAPIV31OperationCallbackOps) { it as? OpenAPIV31CallbackOrReference }"""
        text shouldContain "var Cursor<OpenAPIV31Operation>.callbackOrNull: OpenAPIV31CallbackOrReference?"
    }

    @Test
    fun `emits a plain non-null union property without orNull for a multi-data-value union`() {
        val text = emit(
            model(
                "OpenAPIV31Reference",
                listOf(
                    prop(
                        "type",
                        "OpenAPIV31TypeDefinition",
                        nullable = false,
                        shape = Shape.Union,
                        target = "$PKG.OpenAPIV31TypeDefinition",
                        union = typeDefinitionUnion,
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Reference>.type: Cursor<OpenAPIV31TypeDefinition>"
        text shouldContain """if (v == null) null else p.copy(type = v as OpenAPIV31TypeDefinition)"""
        text shouldNotContain "typeOrNull"
    }

    @Test
    fun `emits narrowing steps for a sealed union sorted by implementation name`() {
        val type = model(
            "OpenAPIV31SchemaOrReference",
            emptyList(),
            isSealed = true,
            // Deliberately unsorted: the emitter must sort by implementation name.
            implementations = listOf("$PKG.OpenAPIV31Schema", "$PKG.OpenAPIV31Reference"),
        )
        emit(type) shouldBe """
            // Generated by :kotlin-openapi-bindings-cursor-generator. Do not edit.
            @file:Suppress("UNCHECKED_CAST", "USELESS_CAST")
            package community.flock.kotlinx.openapi.bindings.cursor

            import community.flock.kotlinx.openapi.bindings.*
            import kotlinx.serialization.json.JsonElement

            val Cursor<OpenAPIV31SchemaOrReference>.asReference: Cursor<OpenAPIV31Reference>
                get() = focus(".asReference", { it as? OpenAPIV31Reference }, { _, v -> v }, { parent -> if (parent is OpenAPIV31Reference) MissReason.IsReference else MissReason.WrongType })

            val Cursor<OpenAPIV31SchemaOrReference>.asSchema: Cursor<OpenAPIV31Schema>
                get() = focus(".asSchema", { it as? OpenAPIV31Schema }, { _, v -> v }, { parent -> if (parent is OpenAPIV31Reference) MissReason.IsReference else MissReason.WrongType })
        """.trimIndent() + "\n"
    }

    @Test
    fun `strips the version prefix for non-data implementations too`() {
        val text = emit(
            model(
                "OpenAPIV31CallbackOrReference",
                emptyList(),
                isSealed = true,
                implementations = callbackUnion.implementations,
            ),
        )
        text shouldContain "val Cursor<OpenAPIV31CallbackOrReference>.asCallbacks: Cursor<OpenAPIV31Callbacks>"
        text shouldContain """get() = focus(".asCallbacks", { it as? OpenAPIV31Callbacks }, { _, v -> v }, { parent -> if (parent is OpenAPIV31Reference) MissReason.IsReference else MissReason.WrongType })"""
        text shouldContain "val Cursor<OpenAPIV31CallbackOrReference>.asReference: Cursor<OpenAPIV31Reference>"
        text shouldNotContain "asOpenAPIV31"
    }

    @Test
    fun `keeps the plain wrong-type reason for a union without a reference implementation`() {
        val text = emit(
            model(
                "OpenAPIV31TypeDefinition",
                emptyList(),
                isSealed = true,
                implementations = typeDefinitionUnion.implementations,
            ),
        )
        text shouldContain """get() = focus(".asSingleType", { it as? OpenAPIV31SingleType }, { _, v -> v }, MissReason.WrongType)"""
        text shouldNotContain "parent is"
    }

    @Test
    fun `treats only an exact Reference short name as the reference`() {
        val text = emit(
            model(
                "OpenAPIV31ThingOrReference",
                emptyList(),
                isSealed = true,
                implementations = listOf("$PKG.OpenAPIV31NotAReference"),
            ),
        )
        text shouldContain "val Cursor<OpenAPIV31ThingOrReference>.asNotAReference: Cursor<OpenAPIV31NotAReference>"
        text shouldNotContain "parent is"
    }

    @Test
    fun `emits a map block accessor narrowing a single-value union`() {
        val text = emit(
            model(
                "OpenAPIV31Schema",
                listOf(
                    prop(
                        "properties",
                        "Map<String, OpenAPIV31SchemaOrReference>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "String",
                        valuePrintedType = "OpenAPIV31SchemaOrReference",
                        target = "$PKG.OpenAPIV31SchemaOrReference",
                        union = schemaUnion,
                        creatable = true,
                    ),
                ),
            ),
        )
        text shouldContain "val Cursor<OpenAPIV31Schema>.properties: Cursor<Map<String, OpenAPIV31SchemaOrReference>>"
        text shouldContain """mapElementProperty<OpenAPIV31Schema, String, OpenAPIV31Schema>(".properties[${'$'}key]", key, openAPIV31SchemaPropertiesOps) { it as? OpenAPIV31Schema }.block()"""
        text shouldContain """propertyOps<OpenAPIV31Schema, OpenAPIV31Schema>({ it.properties }, { p, v -> p.copy(properties = v as Map<String, OpenAPIV31SchemaOrReference>?) }, { emptyMap<String, OpenAPIV31SchemaOrReference>() })"""
    }

    @Test
    fun `emits a map block accessor wrapping value-class keys`() {
        val responseUnion = UnionModel(
            qualifiedName = "$PKG.OpenAPIV31ResponseOrReference",
            implementations = listOf("$PKG.OpenAPIV31Reference", "$PKG.OpenAPIV31Response"),
            singleValue = "$PKG.OpenAPIV31Response",
        )
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop(
                        "responses",
                        "Map<StatusCode, OpenAPIV31ResponseOrReference>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "StatusCode",
                        valuePrintedType = "OpenAPIV31ResponseOrReference",
                        target = "$PKG.OpenAPIV31ResponseOrReference",
                        union = responseUnion,
                    ),
                ),
            ),
        )
        text shouldContain """mapElementProperty<OpenAPIV31Operation, StatusCode, OpenAPIV31Response>(".responses[${'$'}key]", StatusCode(key), openAPIV31OperationResponsesOps) { it as? OpenAPIV31Response }.block()"""
    }

    @Test
    fun `emits a map block accessor for data-class elements`() {
        val text = emit(
            model(
                "OpenAPIV31Model",
                listOf(
                    prop(
                        "paths",
                        "Map<Path, OpenAPIV31PathItem>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "Path",
                        valuePrintedType = "OpenAPIV31PathItem",
                        target = "$PKG.OpenAPIV31PathItem",
                    ),
                ),
            ),
        )
        text shouldContain """mapElementProperty<OpenAPIV31Model, Path, OpenAPIV31PathItem>(".paths[${'$'}key]", Path(key), openAPIV31ModelPathsOps) { it as? OpenAPIV31PathItem }.block()"""
    }

    @Test
    fun `emits a map block accessor over the union when it has no single value`() {
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop(
                        "callbacks",
                        "Map<String, OpenAPIV31CallbackOrReference>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "String",
                        valuePrintedType = "OpenAPIV31CallbackOrReference",
                        target = "$PKG.OpenAPIV31CallbackOrReference",
                        union = callbackUnion,
                    ),
                ),
            ),
        )
        text shouldContain """mapElementProperty<OpenAPIV31Operation, String, OpenAPIV31CallbackOrReference>(".callbacks[${'$'}key]", key, openAPIV31OperationCallbacksOps) { it as? OpenAPIV31CallbackOrReference }.block()"""
    }

    @Test
    fun `skips map block accessors for leaf elements`() {
        val text = emit(
            model(
                "OpenAPIV31Model",
                listOf(
                    prop(
                        "xProperties",
                        "Map<String, JsonElement>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "String",
                        valuePrintedType = "JsonElement",
                    ),
                ),
            ),
        )
        text shouldContain "val Cursor<OpenAPIV31Model>.xProperties: Cursor<Map<String, JsonElement>>"
        text shouldNotContain "fun Cursor<"
    }

    @Test
    fun `emits jsonMediaType for a navigable content map`() {
        val text = emit(
            model(
                "OpenAPIV31RequestBody",
                listOf(
                    prop(
                        "content",
                        "Map<MediaType, OpenAPIV31MediaType>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "MediaType",
                        valuePrintedType = "OpenAPIV31MediaType",
                        target = "$PKG.OpenAPIV31MediaType",
                    ),
                ),
            ),
        )
        text shouldContain """val Cursor<OpenAPIV31RequestBody>.jsonMediaType: Cursor<OpenAPIV31MediaType>"""
        text shouldContain """mapElementProperty<OpenAPIV31RequestBody, MediaType, OpenAPIV31MediaType>(".jsonMediaType", MediaType("application/json"), openAPIV31RequestBodyContentOps) { it as? OpenAPIV31MediaType }"""
    }

    @Test
    fun `emits properties before synthetic steps`() {
        val text = emit(
            model(
                "OpenAPIV31RequestBody",
                listOf(
                    prop("description", "String?", nullable = true, shape = Shape.Leaf),
                    prop(
                        "content",
                        "Map<MediaType, OpenAPIV31MediaType>?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "MediaType",
                        valuePrintedType = "OpenAPIV31MediaType",
                        target = "$PKG.OpenAPIV31MediaType",
                    ),
                ),
            ),
        )
        val description = text.indexOf(".description:")
        val contentVal = text.indexOf(".content: Cursor<")
        val contentOrNull = text.indexOf(".contentOrNull:")
        val contentBlock = text.indexOf("fun Cursor<OpenAPIV31RequestBody>.content(")
        val jsonMediaType = text.indexOf(".jsonMediaType:")
        (description < contentVal && contentVal < contentOrNull && contentOrNull < contentBlock && contentBlock < jsonMediaType) shouldBe true
    }

    @Test
    fun `backticks keyword union property names`() {
        val text = emit(
            model(
                "OpenAPIV31Parameter",
                listOf(
                    prop(
                        "in",
                        "OpenAPIV31RequestBodyOrReference?",
                        nullable = true,
                        shape = Shape.Union,
                        target = "$PKG.OpenAPIV31RequestBodyOrReference",
                        union = requestBodyUnion,
                    ),
                ),
            ),
        )
        text shouldContain """propertyOps<OpenAPIV31Parameter, OpenAPIV31Parameter>({ it.`in` }, { p, v -> p.copy(`in` = v as OpenAPIV31RequestBodyOrReference?) })"""
        text shouldContain "val Cursor<OpenAPIV31Parameter>.`in`: Cursor<OpenAPIV31RequestBody>"
        text shouldContain "var Cursor<OpenAPIV31Parameter>.inOrNull: OpenAPIV31RequestBodyOrReference?"
        text shouldContain """readProperty<OpenAPIV31Parameter>(".in", openAPIV31ParameterInOps) as OpenAPIV31RequestBodyOrReference?"""
    }
}
