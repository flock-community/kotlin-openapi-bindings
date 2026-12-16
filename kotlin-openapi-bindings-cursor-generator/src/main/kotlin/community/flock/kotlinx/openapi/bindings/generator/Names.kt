package community.flock.kotlinx.openapi.bindings.generator

/**
 * Prefixes the bindings library decorates generated type names with. This is
 * the only place the list lives: discovery, the emitter and the coverage guard
 * all defer to [shortName].
 */
internal val VERSION_PREFIXES = listOf("OpenAPIV30", "OpenAPIV31", "OpenAPIV32", "OpenAPIV20")

/**
 * The simple name of [qualifiedOrSimpleName] with a leading version prefix
 * stripped: `OpenAPIV31Reference` and
 * `community.flock.kotlinx.openapi.bindings.OpenAPIV31Reference` both become
 * `Reference`. Names without a known prefix pass through unchanged.
 *
 * This is the single source of truth for recognising the `Reference` union
 * implementation and for the `as<Short>` narrowing step names.
 */
internal fun shortName(qualifiedOrSimpleName: String): String {
    val simple = qualifiedOrSimpleName.substringAfterLast('.')
    val prefix = VERSION_PREFIXES.firstOrNull { simple.startsWith(it) }
    return if (prefix != null) simple.removePrefix(prefix) else simple
}

/**
 * The public version-prism name for a concrete implementation: `OpenAPIV30Model`
 * and `community.flock.kotlinx.openapi.bindings.OpenAPIV31Model` become `v30`
 * and `v31`. Names without a known version prefix return `null`.
 *
 * [SharedEmitter] uses this to emit `Cursor<Family>.vNN` prisms, and the
 * coverage guard derives the expected prisms from the discovered
 * implementations instead of repeating a table.
 */
internal fun versionStepName(qualifiedOrSimpleName: String): String? {
    val simple = qualifiedOrSimpleName.substringAfterLast('.')
    val prefix = VERSION_PREFIXES.firstOrNull { simple.startsWith(it) } ?: return null
    return prefix.removePrefix("OpenAPI").lowercase()
}
