package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlin.test.Test

/**
 * Guards the hybrid generated output:
 *
 * - shared families own every shared-compatible property;
 * - concrete files contain only the disjoint specifics;
 * - unshared/conflicting graphs are emitted for exactly the reachable closure;
 * - no stale file remains in either output directory.
 *
 * Tests run with working directory `kotlin-openapi-bindings-cursor-generator`.
 */
class GeneratedCoverageTest {

    private val generatedDir = File(
        "../kotlin-openapi-bindings-cursor/src/commonMain/kotlin/community/flock/kotlinx/openapi/bindings/cursor/generated",
    )
    private val sharedDir = File(generatedDir, "shared")

    private val discovered = Discovery.discover()
    private val plan = HybridGenerator.plan()

    private val concreteToFamilies: Map<String, Set<String>> = plan.shared
        .filter { !it.isUnion }
        .flatMap { family -> family.implementations.map { it to family.simpleName } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, families) -> families.toSet() }

    private val sharedPropertyNames: Map<String, Set<String>> = concreteToFamilies.mapValues { (_, families) ->
        plan.shared
            .filter { !it.isUnion && it.simpleName in families }
            .flatMap { family -> family.properties.map { it.name } }
            .toSet()
    }

    private fun fileOf(type: ModelType): File = File(generatedDir, "${type.simpleName}Cursors.kt")

    private fun sharedFileOf(type: SharedType): File = File(sharedDir, "Shared${type.simpleName}Cursors.kt")

    @Test
    fun `every planned concrete and shared type has a generated file`() {
        check(plan.concrete.isNotEmpty()) { "Hybrid plan has no concrete types" }
        check(plan.shared.isNotEmpty()) { "Hybrid plan has no shared types" }
        plan.concrete.forEach { type -> fileOf(type).isFile shouldBe true }
        plan.shared.forEach { type -> sharedFileOf(type).isFile shouldBe true }
    }

    @Test
    fun `no stale files in the generated root or shared directory`() {
        check(generatedDir.isDirectory) {
            "Generated cursor directory not found: ${generatedDir.absolutePath} " +
                "(tests must run with working directory `kotlin-openapi-bindings-cursor-generator`)"
        }
        val expectedConcrete = plan.concrete.map { "${it.simpleName}Cursors.kt" }.toSet()
        val actualConcrete = generatedDir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }!!
            .map { it.name }
            .toSet()
        actualConcrete shouldBe expectedConcrete

        val expectedShared = plan.shared.map { "Shared${it.simpleName}Cursors.kt" }.toSet()
        val actualShared = sharedDir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }!!
            .map { it.name }
            .toSet()
        actualShared shouldBe expectedShared
    }

    @Test
    fun `every concrete property is covered by shared or specific declarations`() {
        discovered.filter { !it.isSealed }.forEach { type ->
            if (type.simpleName in SharedDiscovery.SHARED_DATA) {
                val text = fileOf(type).readText()
                type.properties.forEach { property ->
                    check(declaresProperty(text, type.simpleName, property.name)) {
                        "Missing common declaration for ${type.simpleName}.${property.name}"
                    }
                }
                return@forEach
            }
            val covered = sharedPropertyNames[type.simpleName] ?: return@forEach
            val specifics = type.properties.filter { it.name !in covered }
            if (specifics.isEmpty()) {
                check(!fileOf(type).exists()) {
                    "Shared-only type ${type.simpleName} must not get a concrete-only file"
                }
                return@forEach
            }
            val text = fileOf(type).readText()
            specifics.forEach { property ->
                check(declaresProperty(text, type.simpleName, property.name)) {
                    "Missing specific declaration for ${type.simpleName}.${property.name}"
                }
            }
            type.properties.filter { it.name in covered }.forEach { property ->
                check(!declaresProperty(text, type.simpleName, property.name)) {
                    "Shared property ${type.simpleName}.${property.name} must not be duplicated in specifics"
                }
            }
        }
    }

    @Test
    fun `conflicting fields are emitted only in the concrete specifics`() {
        val sharedSchema = sharedFileOf(plan.shared.first { it.simpleName == "Schema" }).readText()
        sharedSchema shouldContain "Cursor<T>.title:"
        sharedSchema shouldNotContain "Cursor<T>.exclusiveMinimum"
        sharedSchema shouldNotContain "Cursor<T>.exclusiveMaximum"
        sharedSchema shouldNotContain "Cursor<T>.discriminator"
        sharedSchema shouldNotContain "Cursor<T>.type:"
        sharedSchema shouldContain "val Cursor<Schema>.v31: Cursor<OpenAPIV31Schema>"

        val specificSchema = File(generatedDir, "OpenAPIV31SchemaCursors.kt").readText()
        specificSchema shouldContain "var Cursor<OpenAPIV31Schema>.exclusiveMinimum: Double?"
        specificSchema shouldContain "var Cursor<OpenAPIV31Schema>.typeOrNull: OpenAPIV31TypeDefinition?"
        specificSchema shouldContain "var Cursor<OpenAPIV31Schema>.discriminatorOrNull: OpenAPIV31Discriminator?"
        specificSchema shouldNotContain "Cursor<OpenAPIV31Schema>.title"
    }

    @Test
    fun `unshared and incomplete-union graphs are emitted only where reachable`() {
        val concreteNames = plan.concrete.map { it.simpleName }
        concreteNames shouldContainAll listOf(
            "OpenAPIV30Discriminator",
            "OpenAPIV31Example",
            "OpenAPIV31ExampleOrReference",
            "OpenAPIV31OAuthFlow",
            "OpenAPIV31OAuthFlows",
            "OpenAPIV31TypeDefinition",
            "OpenAPIV31SingleType",
            "OpenAPIV31TypeArray",
            "OpenAPIV31Components",
            "OpenAPIV31Operation",
            "OpenAPIV31Reference",
            "OpenAPIV31Schema",
            "OpenAPIV31SecurityScheme",
        )
        concreteNames shouldNotContain "OpenAPIV31RequestBody"
        concreteNames shouldNotContain "OpenAPIV31Response"
        concreteNames shouldNotContain "OpenAPIV31Model"
        concreteNames shouldNotContain "OpenAPIV31PathItem"
        concreteNames shouldNotContain "OpenAPIV31MediaType"

        val components = File(generatedDir, "OpenAPIV31ComponentsCursors.kt").readText()
        components shouldContain "Cursor<OpenAPIV31Components>.examples"
        components shouldContain "Cursor<OpenAPIV31Components>.callbacks"
        components shouldNotContain "Cursor<OpenAPIV31Components>.schemas"
    }

    @Test
    fun `unshared unions narrow and unshared data types declare their properties`() {
        plan.concrete
            .filter { it.simpleName !in SharedDiscovery.SHARED_DATA && it.simpleName !in concreteToFamilies }
            .forEach { type ->
                val text = fileOf(type).readText()
                if (type.isSealed) {
                    type.implementations.forEach { implementation ->
                        val declaration = "Cursor<${type.simpleName}>.as${shortName(implementation)}"
                        check(declares(text, declaration)) {
                            "Missing narrowing step `$declaration` in ${fileOf(type).name}"
                        }
                    }
                } else {
                    type.properties.forEach { property ->
                        check(declaresProperty(text, type.simpleName, property.name)) {
                            "Missing declaration for ${type.simpleName}.${property.name}"
                        }
                    }
                }
            }
    }

    private fun declares(text: String, token: String): Boolean = Regex("(?m)^(val|var|fun) " + Regex.escape(token) + "\\s*[:(]").containsMatchIn(text)

    private fun declaresProperty(text: String, owner: String, name: String): Boolean {
        val escapedName = escape(name)
        val propertyDecl = Regex(
            "(?m)^(val|var) Cursor<${Regex.escape(owner)}>\\.${Regex.escape(escapedName)}\\s*:",
        ).containsMatchIn(text)
        val functionDecl = Regex(
            "(?m)^fun Cursor<${Regex.escape(owner)}>\\.${Regex.escape(escapedName)}\\s*\\(",
        ).containsMatchIn(text)
        return propertyDecl || functionDecl
    }

    private fun escape(name: String): String = if (name in HARD_KEYWORDS) "`$name`" else name

    private companion object {
        val HARD_KEYWORDS = setOf(
            "as", "break", "class", "continue", "do", "else", "false", "for", "fun",
            "if", "in", "interface", "is", "null", "object", "package", "return",
            "super", "this", "throw", "true", "try", "typealias", "typeof", "val",
            "var", "when", "while",
        )
    }
}
