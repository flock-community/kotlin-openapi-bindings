package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test

class DeterminismTest {

    @Test
    fun `generating twice produces identical file sets and bytes`() {
        val first = createTempDirectory("determinism-first").toFile()
        val second = createTempDirectory("determinism-second").toFile()
        Generator.generate(first)
        Generator.generate(second)

        val firstFiles = first.listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }
        val secondFiles = second.listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }

        firstFiles.shouldNotBeEmpty()
        firstFiles.map { it.name } shouldBe secondFiles.map { it.name }
        firstFiles.zip(secondFiles).forEach { (a, b) ->
            a.readBytes().contentEquals(b.readBytes()) shouldBe true
        }

        val firstShared = File(first, "shared").listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!
            .sortedBy { it.name }
        val secondShared = File(second, "shared").listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!
            .sortedBy { it.name }
        firstShared.shouldNotBeEmpty()
        firstShared.map { it.name } shouldBe secondShared.map { it.name }
        firstShared.zip(secondShared).forEach { (a, b) ->
            a.readBytes().contentEquals(b.readBytes()) shouldBe true
        }
    }
}
