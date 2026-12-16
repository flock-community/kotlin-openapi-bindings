package community.flock.kotlinx.openapi.bindings.generator

import io.kotest.matchers.shouldBe
import kotlin.test.Test

private const val PKG = "community.flock.kotlinx.openapi.bindings"

class NamesTest {

    @Test
    fun `strips a known version prefix from a simple name`() {
        shortName("OpenAPIV30Model") shouldBe "Model"
        shortName("OpenAPIV31Schema") shouldBe "Schema"
        shortName("OpenAPIV32Reference") shouldBe "Reference"
        shortName("OpenAPIV20Model") shouldBe "Model"
    }

    @Test
    fun `strips the prefix from a qualified name`() {
        shortName("$PKG.OpenAPIV31PathItem") shouldBe "PathItem"
        shortName("$PKG.OpenAPIV31Model") shouldBe "Model"
    }

    @Test
    fun `leaves names without a known prefix unchanged`() {
        shortName("InfoObject") shouldBe "InfoObject"
        shortName("$PKG.Server") shouldBe "Server"
        shortName("Reference") shouldBe "Reference"
    }

    @Test
    fun `reference detection is an exact short-name match`() {
        shortName("$PKG.OpenAPIV31Reference") shouldBe "Reference"
        shortName("OpenAPIV31Reference") shouldBe "Reference"
        shortName("OpenAPIV31NotAReference") shouldBe "NotAReference"
        shortName("OpenAPIV31References") shouldBe "References"
        (shortName("$PKG.OpenAPIV31NotAReference") == "Reference") shouldBe false
    }

    @Test
    fun `derives the version step from an implementation name`() {
        versionStepName("OpenAPIV30Model") shouldBe "v30"
        versionStepName("$PKG.OpenAPIV31Model") shouldBe "v31"
        versionStepName("OpenAPIV32Model") shouldBe "v32"
        versionStepName("OpenAPIV20Model") shouldBe "v20"
    }

    @Test
    fun `version step derivation ignores names without a version prefix`() {
        versionStepName("InfoObject") shouldBe null
        versionStepName("$PKG.Server") shouldBe null
    }
}
