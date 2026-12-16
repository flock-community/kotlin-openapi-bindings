package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test

private const val PKG = "community.flock.kotlinx.openapi.bindings"

class EmitterTest {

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
        wrapper: String? = null,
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
        wrapper = wrapper,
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

    private fun tempDir() = createTempDirectory("emitter-test").toFile()

    private fun emit(type: ModelType): String {
        val dir = tempDir()
        Emitter.emit(listOf(type), dir)
        return File(dir, "${type.simpleName}Cursors.kt").readText()
    }

    @Test
    fun `emits leaf ops and a thin accessor`() {
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(prop("summary", "String?", nullable = true, shape = Shape.Leaf)),
            ),
        )

        text shouldContain "private val openAPIV31OperationSummaryOps: PropertyOps<OpenAPIV31Operation> = " +
            "propertyOps<OpenAPIV31Operation, OpenAPIV31Operation>({ it.summary }, { p, v -> p.copy(summary = v as String?) })"
        text shouldContain "var Cursor<OpenAPIV31Operation>.summary: String?"
        text shouldContain """get() = readProperty<OpenAPIV31Operation>(".summary", openAPIV31OperationSummaryOps) as String?"""
        text shouldContain """current = writeProperty<OpenAPIV31Operation>(".summary", v, openAPIV31OperationSummaryOps)"""
    }

    @Test
    fun `emits a container declaration and orNull when nullable`() {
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

        text shouldContain """propertyOps<OpenAPIV31Model, OpenAPIV31Model>({ it.paths }, { p, v -> p.copy(paths = v as Map<Path, OpenAPIV31PathItem>?) })"""
        text shouldContain "val Cursor<OpenAPIV31Model>.paths: Cursor<Map<Path, OpenAPIV31PathItem>>"
        text shouldContain """focusProperty<OpenAPIV31Model, Map<Path, OpenAPIV31PathItem>>(".paths", openAPIV31ModelPathsOps) { it as? Map<Path, OpenAPIV31PathItem> }"""
        text shouldContain "var Cursor<OpenAPIV31Model>.pathsOrNull: Map<Path, OpenAPIV31PathItem>?"
        text shouldContain """readProperty<OpenAPIV31Model>(".paths", openAPIV31ModelPathsOps) as Map<Path, OpenAPIV31PathItem>?"""
    }

    @Test
    fun `emits a navigable declaration and orNull when nullable`() {
        val text = emit(
            model(
                "OpenAPIV31Model",
                listOf(
                    prop(
                        "components",
                        "OpenAPIV31Components?",
                        nullable = true,
                        shape = Shape.Navigable,
                        target = "$PKG.OpenAPIV31Components",
                    ),
                ),
            ),
        )

        text shouldContain """propertyOps<OpenAPIV31Model, OpenAPIV31Model>({ it.components }, { p, v -> p.copy(components = v as OpenAPIV31Components?) })"""
        text shouldContain "val Cursor<OpenAPIV31Model>.components: Cursor<OpenAPIV31Components>"
        text shouldContain """focusProperty<OpenAPIV31Model, OpenAPIV31Components>(".components", openAPIV31ModelComponentsOps) { it as? OpenAPIV31Components }"""
        text shouldContain "var Cursor<OpenAPIV31Model>.componentsOrNull: OpenAPIV31Components?"
        text shouldNotContain "componentsOrCreate"
    }

    @Test
    fun `emits a non-null navigable without orNull`() {
        val text = emit(
            model(
                "OpenAPIV31Model",
                listOf(prop("info", "InfoObject", nullable = false, shape = Shape.Navigable, target = "$PKG.InfoObject")),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Model>.info: Cursor<InfoObject>"
        text shouldContain """focusProperty<OpenAPIV31Model, InfoObject>(".info", openAPIV31ModelInfoOps) { it as? InfoObject }"""
        text shouldContain """if (v == null) null else p.copy(info = v as InfoObject)"""
        text shouldNotContain "infoOrNull"
        text shouldNotContain "infoOrCreate"
    }

    @Test
    fun `emits a non-null list container without orNull`() {
        val text = emit(
            model(
                "OpenAPIV31Model",
                listOf(
                    prop(
                        "servers",
                        "List<Server>",
                        nullable = false,
                        shape = Shape.Container,
                        container = ContainerKind.LIST,
                        valuePrintedType = "Server",
                        target = "$PKG.Server",
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Model>.servers: Cursor<List<Server>>"
        text shouldContain """focusProperty<OpenAPIV31Model, List<Server>>(".servers", openAPIV31ModelServersOps) { it as? List<Server> }"""
        text shouldContain """if (v == null) null else p.copy(servers = v as List<Server>)"""
        text shouldNotContain "serversOrNull"
        text shouldNotContain "serversOrCreate"
    }

    @Test
    fun `backticks hard keyword names`() {
        val text = emit(
            model(
                "OpenAPIV31Parameter",
                listOf(prop("in", "OpenAPIV31ParameterLocation", nullable = false, shape = Shape.Leaf)),
            ),
        )

        text shouldContain """({ it.`in` }, { p, v -> if (v == null) null else p.copy(`in` = v as OpenAPIV31ParameterLocation) })"""
        text shouldContain "var Cursor<OpenAPIV31Parameter>.`in`: OpenAPIV31ParameterLocation"
        text shouldContain """readProperty<OpenAPIV31Parameter>(".in", openAPIV31ParameterInOps) as OpenAPIV31ParameterLocation"""
    }

    @Test
    fun `emits union properties`() {
        val union = UnionModel("$PKG.OpenAPIV31RequestBodyOrReference", listOf("$PKG.OpenAPIV31Reference"), null)
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop("summary", "String?", nullable = true, shape = Shape.Leaf),
                    prop(
                        "requestBody",
                        "OpenAPIV31RequestBodyOrReference?",
                        nullable = true,
                        shape = Shape.Union,
                        target = "$PKG.OpenAPIV31RequestBodyOrReference",
                        union = union,
                    ),
                ),
            ),
        )

        text shouldContain "summary"
        text shouldContain "val Cursor<OpenAPIV31Operation>.requestBody: Cursor<OpenAPIV31RequestBodyOrReference>"
        text shouldContain "requestBodyOrNull"
        text shouldContain """{ p, v -> p.copy(requestBody = v as OpenAPIV31RequestBodyOrReference?) }"""
    }

    @Test
    fun `emits a file for a type whose properties are all unions`() {
        val dir = tempDir()
        val union = UnionModel("$PKG.OpenAPIV31RequestBodyOrReference", listOf("$PKG.OpenAPIV31Reference"), null)
        val type = model(
            "OnlyUnion",
            listOf(
                prop(
                    "requestBody",
                    "OpenAPIV31RequestBodyOrReference?",
                    nullable = true,
                    shape = Shape.Union,
                    target = "$PKG.OpenAPIV31RequestBodyOrReference",
                    union = union,
                ),
            ),
        )
        Emitter.emit(listOf(type), dir)
        File(dir, "OnlyUnionCursors.kt").exists() shouldBe true
    }

    @Test
    fun `clears existing kt files before writing`() {
        val dir = tempDir()
        File(dir, "StaleCursors.kt").writeText("// stale\n")
        File(dir, "keep.txt").writeText("not kotlin")
        val type = model("InfoObject", listOf(prop("title", "String", nullable = false, shape = Shape.Leaf)))
        Emitter.emit(listOf(type), dir)
        File(dir, "StaleCursors.kt").exists() shouldBe false
        File(dir, "keep.txt").exists() shouldBe true
        File(dir, "InfoObjectCursors.kt").exists() shouldBe true
    }

    @Test
    fun `keeps declarations in property order`() {
        val text = emit(
            model(
                "OpenAPIV31Operation",
                listOf(
                    prop("summary", "String?", nullable = true, shape = Shape.Leaf),
                    prop("operationId", "String?", nullable = true, shape = Shape.Leaf),
                    prop("deprecated", "Boolean?", nullable = true, shape = Shape.Leaf),
                ),
            ),
        )
        val summary = text.indexOf(".summary:")
        val operationId = text.indexOf(".operationId:")
        val deprecated = text.indexOf(".deprecated:")
        (summary < operationId && operationId < deprecated) shouldBe true
    }

    @Test
    fun `emits orCreate for creatable nullable properties only`() {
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
                        creatable = true,
                    ),
                    prop(
                        "components",
                        "OpenAPIV31Components?",
                        nullable = true,
                        shape = Shape.Navigable,
                        target = "$PKG.OpenAPIV31Components",
                        creatable = true,
                    ),
                    prop(
                        "info",
                        "InfoObject",
                        nullable = false,
                        shape = Shape.Navigable,
                        target = "$PKG.InfoObject",
                        creatable = true,
                    ),
                    prop(
                        "discriminator",
                        "OpenAPIV31Discriminator?",
                        nullable = true,
                        shape = Shape.Navigable,
                        target = "$PKG.OpenAPIV31Discriminator",
                        creatable = false,
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Model>.pathsOrCreate: Cursor<Map<Path, OpenAPIV31PathItem>>"
        text shouldContain "{ emptyMap<Path, OpenAPIV31PathItem>() }"
        text shouldContain "val Cursor<OpenAPIV31Model>.componentsOrCreate: Cursor<OpenAPIV31Components>"
        text shouldContain "{ OpenAPIV31Components() }"
        text shouldNotContain "infoOrCreate"
        text shouldNotContain "discriminatorOrCreate"
    }

    @Test
    fun `emits orCreate for a creatable auto-narrowed union`() {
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
                        union = UnionModel(
                            "$PKG.OpenAPIV31RequestBodyOrReference",
                            listOf("$PKG.OpenAPIV31Reference", "$PKG.OpenAPIV31RequestBody"),
                            "$PKG.OpenAPIV31RequestBody",
                        ),
                        creatable = true,
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV31Operation>.requestBodyOrCreate: Cursor<OpenAPIV31RequestBody>"
        text shouldContain """orCreateProperty<OpenAPIV31Operation, OpenAPIV31RequestBody>(".requestBody", openAPIV31OperationRequestBodyOps) { it as? OpenAPIV31RequestBody }"""
        text shouldContain "{ OpenAPIV31RequestBody() }"
    }

    @Test
    fun `emits a map wrapper property as a navigable map`() {
        val text = emit(
            model(
                "OpenAPIV20Response",
                listOf(
                    prop(
                        "links",
                        "OpenAPIV20Links?",
                        nullable = true,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "String",
                        valuePrintedType = "OpenAPIV20LinkOrReference",
                        target = "$PKG.OpenAPIV20LinkOrReference",
                        union = UnionModel(
                            "$PKG.OpenAPIV20LinkOrReference",
                            listOf("$PKG.OpenAPIV20Link", "$PKG.OpenAPIV20Reference"),
                            "$PKG.OpenAPIV20Link",
                        ),
                        wrapper = "$PKG.OpenAPIV20Links",
                        creatable = true,
                    ),
                ),
            ),
        )

        text shouldContain "val Cursor<OpenAPIV20Response>.links: Cursor<Map<String, OpenAPIV20LinkOrReference>>"
        text shouldContain "var Cursor<OpenAPIV20Response>.linksOrNull: OpenAPIV20Links?"
        text shouldContain "val Cursor<OpenAPIV20Response>.linksOrCreate: Cursor<Map<String, OpenAPIV20LinkOrReference>>"
        text shouldContain """if (v == null) p.copy(links = null) else p.copy(links = OpenAPIV20Links((v as Map<String, OpenAPIV20LinkOrReference>).entries))"""
        text shouldContain """mapElementProperty<OpenAPIV20Response, String, OpenAPIV20Link>(".links[${'$'}key]", key, openAPIV20ResponseLinksOps) { it as? OpenAPIV20Link }.block()"""
    }

    @Test
    fun `emits a clean map block call without parent lookup`() {
        val union = UnionModel(
            qualifiedName = "$PKG.OpenAPIV31SchemaOrReference",
            implementations = listOf("$PKG.OpenAPIV31Schema", "$PKG.OpenAPIV31Reference"),
            singleValue = "$PKG.OpenAPIV31Schema",
        )
        val text = emit(
            model(
                "OpenAPIV31Schema",
                listOf(
                    prop(
                        "properties",
                        "Map<String, OpenAPIV31SchemaOrReference>",
                        nullable = false,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "String",
                        valuePrintedType = "OpenAPIV31SchemaOrReference",
                        target = "$PKG.OpenAPIV31SchemaOrReference",
                        union = union,
                    ),
                ),
            ),
        )

        text shouldContain """mapElementProperty<OpenAPIV31Schema, String, OpenAPIV31Schema>(".properties[${'$'}key]", key, openAPIV31SchemaPropertiesOps) { it as? OpenAPIV31Schema }.block()"""
        text shouldNotContain "parent.properties"
    }

    @Test
    fun `emits a clean jsonMediaType accessor`() {
        val text = emit(
            model(
                "OpenAPIV31RequestBody",
                listOf(
                    prop(
                        "content",
                        "Map<MediaType, OpenAPIV31MediaType>",
                        nullable = false,
                        shape = Shape.Container,
                        container = ContainerKind.MAP,
                        keyPrintedType = "MediaType",
                        valuePrintedType = "OpenAPIV31MediaType",
                        target = "$PKG.OpenAPIV31MediaType",
                    ),
                ),
            ),
        )

        text shouldContain """propertyOps<OpenAPIV31RequestBody, OpenAPIV31RequestBody>({ it.content }, { p, v -> if (v == null) null else p.copy(content = v as Map<MediaType, OpenAPIV31MediaType>) })"""
        text shouldContain """val Cursor<OpenAPIV31RequestBody>.jsonMediaType: Cursor<OpenAPIV31MediaType>"""
        text shouldContain """mapElementProperty<OpenAPIV31RequestBody, MediaType, OpenAPIV31MediaType>(".jsonMediaType", MediaType("application/json"), openAPIV31RequestBodyContentOps) { it as? OpenAPIV31MediaType }"""
        text shouldNotContain "it.content?.get"
        text shouldNotContain "r.content ?:"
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
}
