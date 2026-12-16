package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.test.Test

/**
 * Guards the committed shared-layer cursors against drift:
 * every shared family has a file, every shared property is declared, every
 * marker union narrows to its shared targets, every non-union family uses a
 * generic receiver and exposes its version prisms, and no stale file lingers.
 */
class SharedCoverageTest {

    private val generatedDir = File(
        "../kotlin-openapi-bindings-cursor/src/commonMain/kotlin/community/flock/kotlinx/openapi/bindings/cursor/generated/shared",
    )

    private val types = SharedDiscovery.discover()

    private fun fileOf(type: SharedType): File {
        check(generatedDir.isDirectory) {
            "Shared generated cursor directory not found: ${generatedDir.absolutePath} " +
                "(tests must run with working directory `kotlin-openapi-bindings-cursor-generator`)"
        }
        return File(generatedDir, "Shared${type.simpleName}Cursors.kt")
    }

    @Test
    fun `every shared type has a generated file`() {
        check(types.isNotEmpty()) { "SharedDiscovery returned no shared types" }
        types.forEach { type -> fileOf(type).isFile shouldBe true }
    }

    @Test
    fun `every shared property is declared`() {
        types.filter { !it.isUnion }.forEach { type ->
            val text = fileOf(type).readText()
            type.properties.forEach { property ->
                val name = escape(property.name)
                check(
                    declaresProperty(text, type.simpleName, name) ||
                        Regex(
                            "(?m)^fun (?:<T : ${Regex.escape(type.simpleName)}> )?Cursor<(?:T|${Regex.escape(type.simpleName)})>\\.${Regex.escape(name)}\\s*\\(",
                        ).containsMatchIn(text),
                ) {
                    "Missing declaration for ${type.simpleName}.${property.name} in ${fileOf(type).name}"
                }
            }
        }
    }

    @Test
    fun `every nullable navigable property has an OrNull accessor`() {
        types.filter { !it.isUnion }.forEach { type ->
            val text = fileOf(type).readText()
            type.properties
                .filter { it.nullable && it.type !is SharedValueType.Leaf }
                .forEach { property ->
                    check(declaresProperty(text, type.simpleName, escape(property.name + "OrNull"))) {
                        "Missing OrNull accessor for ${type.simpleName}.${property.name} in ${fileOf(type).name}"
                    }
                }
        }
    }

    @Test
    fun `every marker union narrows to each shared target`() {
        types.filter { it.isUnion }.forEach { type ->
            val text = fileOf(type).readText()
            type.unionTargets.forEach { target ->
                val declaration = "Cursor<${type.simpleName}>.as$target"
                check(declares(text, declaration)) {
                    "Missing narrowing step: expected `$declaration` in ${fileOf(type).name}"
                }
            }
        }
    }

    @Test
    fun `all shared families use generic receivers and expose version prisms`() {
        types.filter { !it.isUnion }.forEach { type ->
            val text = fileOf(type).readText()
            check(text.contains("<T : ${type.simpleName}> Cursor<T>.")) {
                "Shared family ${type.simpleName} must use a generic receiver in ${fileOf(type).name}"
            }
            type.implementations.forEach { implementation ->
                val step = checkNotNull(versionStepName(implementation)) {
                    "Cannot derive a version step for $implementation in ${fileOf(type).name}"
                }
                val declaration = "Cursor<${type.simpleName}>.$step"
                check(declares(text, declaration)) {
                    "Missing version prism: expected `$declaration` to $implementation in ${fileOf(type).name}"
                }
            }
        }
        types.filter { it.isUnion }.forEach { type ->
            val text = fileOf(type).readText()
            check(!text.contains("<T : ${type.simpleName}>")) {
                "Shared union ${type.simpleName} must use an exact receiver in ${fileOf(type).name}"
            }
        }
    }

    @Test
    fun `no stale shared files`() {
        check(generatedDir.isDirectory) {
            "Shared generated cursor directory not found: ${generatedDir.absolutePath}"
        }
        val expected = types.map { "Shared${it.simpleName}Cursors.kt" }.toSet()
        val actual = generatedDir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }!!
            .map { it.name }
            .toSet()
        actual shouldBe expected
    }

    private fun declares(text: String, token: String): Boolean = Regex("(?m)^(val|var|fun) " + Regex.escape(token) + "\\s*[:(]").containsMatchIn(text)

    private fun declaresProperty(text: String, owner: String, name: String): Boolean = Regex(
        "(?m)^(val|var) (?:<T : ${Regex.escape(owner)}> )?Cursor<(?:T|${Regex.escape(owner)})>\\.${Regex.escape(name)}\\s*:",
    ).containsMatchIn(text)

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
