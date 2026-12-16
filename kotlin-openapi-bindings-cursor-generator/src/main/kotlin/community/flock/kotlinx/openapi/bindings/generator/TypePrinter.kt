package community.flock.kotlinx.openapi.bindings.generator

import kotlin.reflect.KClass
import kotlin.reflect.KType

/**
 * Renders a [KType] as Kotlin source text using simple names.
 *
 * `kotlin.`/`kotlin.collections.` types reduce to their simple name (`String`,
 * `Map`, `List`); model and value-class names pass through unchanged. Type
 * arguments are rendered recursively and `?` is appended for nullable types.
 * No imports are produced — the emitter adds them from the used simple names.
 *
 * Unsupported shapes fail loudly instead of emitting invalid source: a star
 * projection (`List<*>`) or a type without a class classifier (a type
 * parameter) throws [IllegalStateException]. The generator only ever sees
 * concrete, fully-resolved property types.
 */
object TypePrinter {

    fun print(type: KType): String {
        val classifier = type.classifier as? KClass<*>
            ?: throw IllegalStateException("Unsupported type: $type")
        val name = classifier.simpleName ?: throw IllegalStateException("Unsupported type: $type")
        val arguments = type.arguments
        val renderedArguments = if (arguments.isEmpty()) {
            ""
        } else {
            arguments.joinToString(", ", "<", ">") { argument ->
                argument.type?.let { print(it) } ?: throw IllegalStateException("Unsupported type: $type")
            }
        }
        val nullability = if (type.isMarkedNullable) "?" else ""
        return name + renderedArguments + nullability
    }
}
