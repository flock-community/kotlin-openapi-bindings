package community.flock.kotlinx.openapi.bindings.generator

import community.flock.kotlinx.openapi.bindings.OpenAPIV31PathItem
import community.flock.kotlinx.openapi.bindings.Path
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.reflect.typeOf
import kotlin.test.Test

class TypePrinterTest {

    @Test
    fun `prints primitives and nullability`() {
        TypePrinter.print(typeOf<String>()) shouldBe "String"
        TypePrinter.print(typeOf<String?>()) shouldBe "String?"
        TypePrinter.print(typeOf<Int?>()) shouldBe "Int?"
        TypePrinter.print(typeOf<Boolean>()) shouldBe "Boolean"
    }

    @Test
    fun `prints model maps and lists`() {
        TypePrinter.print(typeOf<Map<Path, OpenAPIV31PathItem>?>())
            .shouldBe("Map<Path, OpenAPIV31PathItem>?")
        TypePrinter.print(typeOf<List<Map<String, List<String>>>?>())
            .shouldBe("List<Map<String, List<String>>>?")
    }

    @Test
    fun `throws on a star projection instead of printing a placeholder`() {
        val failure = shouldThrow<IllegalStateException> { TypePrinter.print(typeOf<List<*>>()) }
        failure.message shouldContain "Unsupported type: "
        failure.message shouldContain "List<*>"
    }
}
