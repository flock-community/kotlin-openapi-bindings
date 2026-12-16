package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test

class SharedEmitterTest {

    private fun tempDir() = createTempDirectory("shared-emitter-test").toFile()

    private val types = SharedDiscovery.discover()

    @Test
    fun `emits generic root receivers and version-miss dispatch`() {
        val dir = tempDir()
        SharedEmitter.emit(types.filter { it.simpleName in setOf("OpenAPIV3Model", "PathItem") }, dir)

        val root = File(dir, "SharedOpenAPIV3ModelCursors.kt").readText()
        root shouldContain "private val openAPIV3ModelWebhooksOps: List<PropertyOps<OpenAPIV3Model>?> = listOf("
        root shouldContain "    null,"
        root shouldContain """propertyOps<OpenAPIV3Model, OpenAPIV31Model>({ it.webhooks }, { p, v -> p.copy(webhooks = v as Map<String, OpenAPIV31PathItemOrReference>?) }, { emptyMap<String, PathItemOrReference>() })"""
        root shouldContain "val <T : OpenAPIV3Model> Cursor<T>.webhooks: Cursor<Map<String, PathItemOrReference>>"
        root shouldContain """focusProperty<OpenAPIV3Model, T, Map<String, PathItemOrReference>>(".webhooks", openAPIV3ModelWebhooksOps, openAPIV3ModelIndex) { it as? Map<String, PathItemOrReference> }"""
        root shouldContain "var <T : OpenAPIV3Model> Cursor<T>.jsonSchemaDialect: String?"
        root shouldContain """readProperty<OpenAPIV3Model, T>(".jsonSchemaDialect", openAPIV3ModelJsonSchemaDialectOps, openAPIV3ModelIndex) as String?"""
        root shouldContain "val Cursor<OpenAPIV3Model>.v30: Cursor<OpenAPIV30Model>"
        root shouldContain "val Cursor<OpenAPIV3Model>.v31: Cursor<OpenAPIV31Model>"
        root shouldContain "val Cursor<OpenAPIV3Model>.v32: Cursor<OpenAPIV32Model>"
        root shouldContain "focus(\".v31\", { it as? OpenAPIV31Model }, { _, v -> v }, MissReason.WrongVersion)"

        val pathItem = File(dir, "SharedPathItemCursors.kt").readText()
        pathItem shouldContain "val <T : PathItem> Cursor<T>.query: Cursor<Operation>"
        pathItem shouldContain """focusProperty<PathItem, T, Operation>(".query", pathItemQueryOps, pathItemIndex) { it as? Operation }"""
        pathItem shouldContain """propertyOps<PathItem, OpenAPIV32PathItem>({ it.query }, { p, v -> p.copy(query = v as OpenAPIV32Operation?) }, { OpenAPIV32Operation() })"""
        pathItem shouldContain "val Cursor<PathItem>.v32: Cursor<OpenAPIV32PathItem>"
    }

    @Test
    fun `emits union narrowing and shared family targets`() {
        val dir = tempDir()
        SharedEmitter.emit(types.filter { it.simpleName in setOf("SchemaOrReferenceOrBoolean", "SchemaOrReference") }, dir)

        val union = File(dir, "SharedSchemaOrReferenceOrBooleanCursors.kt").readText()
        union shouldContain "val Cursor<SchemaOrReferenceOrBoolean>.asBooleanValue: Cursor<BooleanValue>"
        union shouldContain "val Cursor<SchemaOrReferenceOrBoolean>.asSchema: Cursor<Schema>"
        union shouldContain "val Cursor<SchemaOrReferenceOrBoolean>.asReference: Cursor<Reference>"
        union shouldContain "parent -> if (parent is Reference) MissReason.IsReference else MissReason.WrongType"
        union shouldContain "v as SchemaOrReferenceOrBoolean"

        val narrow = File(dir, "SharedSchemaOrReferenceCursors.kt").readText()
        narrow shouldContain "val Cursor<SchemaOrReference>.asSchema: Cursor<Schema>"
        narrow shouldContain "val Cursor<SchemaOrReference>.asReference: Cursor<Reference>"
    }

    @Test
    fun `emits map block accessors that rebuild concrete versioned maps`() {
        val dir = tempDir()
        SharedEmitter.emit(types.filter { it.simpleName in setOf("Response", "Components") }, dir)

        val components = File(dir, "SharedComponentsCursors.kt").readText()
        components shouldContain "fun <T : Components> Cursor<T>.schemas("
        components shouldContain """mapElementProperty<Components, T, String, Schema>(".schemas[${'$'}key]", key, componentsSchemasOps, componentsIndex) { it as? Schema }.block()"""
        components shouldContain """propertyOps<Components, OpenAPIV30Components>({ it.schemas }, { p, v -> p.copy(schemas = v as Map<String, OpenAPIV30SchemaOrReference>?) }, { emptyMap<String, SchemaOrReference>() })"""
        components shouldContain "fun <T : Components> Cursor<T>.pathItems("
        components shouldContain "private val componentsPathItemsOps: List<PropertyOps<Components>?> = listOf(\n    null,"
        components shouldNotContain "fun <T : Components> Cursor<T>.examples("

        val response = File(dir, "SharedResponseCursors.kt").readText()
        response shouldContain "fun <T : Response> Cursor<T>.links("
        response shouldContain """mapElementProperty<Response, T, String, Link>(".links[${'$'}key]", key, responseLinksOps, responseIndex) { it as? Link }.block()"""
        response shouldContain """propertyOps<Response, OpenAPIV30Response>({ it.links }, { p, v -> if (v == null) p.copy(links = null) else p.copy(links = OpenAPIV30Links((v as Map<String, OpenAPIV30LinkOrReference>).entries)) }, { emptyMap<String, LinkOrReference>() })"""
        response shouldContain "val <T : Response> Cursor<T>.jsonMediaType: Cursor<MediaTypeObject>"
        response shouldContain """mapElementProperty<Response, T, MediaType, MediaTypeObject>(".jsonMediaType", MediaType("application/json"), responseContentOps, responseIndex) { it as? MediaTypeObject }"""
        // 3.2 content maps may hold a $ref: the whole map is the union, blocks narrow to MediaTypeObject.
        response shouldContain "val <T : Response> Cursor<T>.content: Cursor<Map<MediaType, MediaTypeObjectOrReference>>"
        response shouldContain """propertyOps<Response, OpenAPIV30Response>({ it.content }, { p, v -> p.copy(content = v as Map<MediaType, OpenAPIV30MediaType>?) }, { emptyMap<MediaType, MediaTypeObjectOrReference>() })"""
        response shouldContain """propertyOps<Response, OpenAPIV32Response>({ it.content }, { p, v -> p.copy(content = v as Map<MediaType, OpenAPIV32MediaTypeOrReference>?) }, { emptyMap<MediaType, MediaTypeObjectOrReference>() })"""
        components shouldContain """mapElementProperty<Components, T, String, MediaTypeObject>(".mediaTypes[${'$'}key]", key, componentsMediaTypesOps, componentsIndex) { it as? MediaTypeObject }.block()"""
    }

    @Test
    fun `clears stale shared files and keeps each file deterministic`() {
        val first = tempDir()
        val second = tempDir()
        File(first, "StaleCursors.kt").writeText("// stale\n")
        SharedEmitter.emit(types, first)
        SharedEmitter.emit(types, second)

        File(first, "StaleCursors.kt").exists() shouldBe false
        val firstFiles = first.listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }
        val secondFiles = second.listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }
        firstFiles.map { it.name } shouldBe secondFiles.map { it.name }
        firstFiles.zip(secondFiles).forEach { (a, b) ->
            a.readBytes().contentEquals(b.readBytes()) shouldBe true
        }
    }

    @Test
    fun `emits nullable OrNull and OrCreate accessors with concrete creators`() {
        val dir = tempDir()
        SharedEmitter.emit(types.filter { it.simpleName == "Operation" }, dir)

        val text = File(dir, "SharedOperationCursors.kt").readText()
        text shouldContain "var <T : Operation> Cursor<T>.requestBodyOrNull: RequestBodyOrReference?"
        text shouldContain """readProperty<Operation, T>(".requestBody", operationRequestBodyOps, operationIndex) as RequestBodyOrReference?"""
        text shouldContain "val <T : Operation> Cursor<T>.requestBodyOrCreate: Cursor<RequestBody>"
        text shouldContain """orCreateProperty<Operation, T, RequestBody>(".requestBody", operationRequestBodyOps, operationIndex) { it as? RequestBody }"""
        text shouldContain """propertyOps<Operation, OpenAPIV30Operation>({ it.requestBody }, { p, v -> p.copy(requestBody = v as OpenAPIV30RequestBodyOrReference?) }, { OpenAPIV30RequestBody() })"""
        text shouldContain """propertyOps<Operation, OpenAPIV31Operation>({ it.requestBody }, { p, v -> p.copy(requestBody = v as OpenAPIV31RequestBodyOrReference?) }, { OpenAPIV31RequestBody() })"""
    }
}
