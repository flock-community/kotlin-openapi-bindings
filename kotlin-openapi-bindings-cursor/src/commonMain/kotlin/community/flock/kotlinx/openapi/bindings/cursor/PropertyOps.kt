package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.Reference

/**
 * Operations for one property on one concrete model type.
 *
 * A shared property has a `List<PropertyOps<Family>?>` with one entry per
 * concrete model type, or `null` when the property is unavailable on that type.
 * A concrete-specific property holds a single [PropertyOps]. In both cases the
 * public accessors (`name`, `nameOrNull`, `nameOrCreate`, map-element blocks
 * and `jsonMediaType`) use the same operations, so the getter, setter and
 * creation logic exists once per property and model type.
 *
 * [get] reads the whole property value, [set] accepts either a whole value or
 * a narrowed focus value and returns `null` when the write is not possible for
 * this concrete model type, [create] builds the default child for `…OrCreate`,
 * and [reason] optionally overrides the default miss classification derived
 * from the read value.
 */
internal interface PropertyOps<A : Any> {

    fun get(parent: A): Any?

    fun set(parent: A, value: Any?): A?

    fun create(): Any? = null

    fun reason(parent: A): MissReason? = null
}

/** Binds [getter], [setter], [creator] and [reasoner] to concrete type [C]. */
@Suppress("UNCHECKED_CAST")
internal fun <A : Any, C : A> propertyOps(
    getter: (C) -> Any?,
    setter: (C, Any?) -> C?,
    creator: (() -> Any?)? = null,
    reasoner: ((C) -> MissReason)? = null,
): PropertyOps<A> = object : PropertyOps<A> {
    override fun get(parent: A): Any? = getter(parent as C)

    override fun set(parent: A, value: Any?): A? = setter(parent as C, value)

    override fun create(): Any? = creator?.invoke()

    override fun reason(parent: A): MissReason? = reasoner?.invoke(parent as C)
}

private fun defaultMissReason(value: Any?): MissReason = when {
    value == null -> MissReason.Absent
    value is Reference -> MissReason.IsReference
    else -> MissReason.WrongType
}

// Helpers for concrete/common cursors, which have one PropertyOps per property.

@Suppress("UNUSED_PARAMETER")
internal fun <A : Any> Cursor<A>.readProperty(
    label: String,
    ops: PropertyOps<A>,
): Any? = ops.get(current)

internal fun <A : Any> Cursor<A>.writeProperty(
    label: String,
    value: Any?,
    ops: PropertyOps<A>,
): A = ops.set(current, value) ?: miss(label, MissReason.NotSupportedInVersion)

internal fun <A : Any, F : Any> Cursor<A>.focusProperty(
    label: String,
    ops: PropertyOps<A>,
    narrow: (Any?) -> F?,
): Cursor<F> = focus(
    label,
    { parent -> ops.get(parent)?.let(narrow) },
    { parent, value -> ops.set(parent, value) ?: miss(label, MissReason.NotSupportedInVersion) },
    { parent -> ops.reason(parent) ?: defaultMissReason(ops.get(parent)) },
)

internal fun <A : Any, F : Any> Cursor<A>.orCreateProperty(
    label: String,
    ops: PropertyOps<A>,
    narrow: (Any?) -> F?,
): Cursor<F> = focusOrCreate(
    label,
    { parent -> ops.get(parent)?.let(narrow) },
    { parent, value -> ops.set(parent, value) ?: miss(label, MissReason.NotSupportedInVersion) },
    { MissReason.NotSupportedInVersion },
    { ops.create()?.let(narrow) },
)

@Suppress("UNCHECKED_CAST")
internal fun <A : Any, K, F : Any> Cursor<A>.mapElementProperty(
    label: String,
    key: K,
    ops: PropertyOps<A>,
    narrow: (Any?) -> F?,
): Cursor<F> = focus(
    label,
    { parent ->
        val map = ops.get(parent) as? Map<*, *>
        map?.get(key)?.let(narrow)
    },
    { parent, value ->
        val map = (ops.get(parent) as? Map<K, Any?>) ?: emptyMap()
        val updated = map + (key to value)
        ops.set(parent, updated) ?: miss(label, MissReason.NotSupportedInVersion)
    },
    { parent ->
        val map = ops.get(parent) as? Map<*, *>
        ops.reason(parent) ?: defaultMissReason(map?.get(key))
    },
)

// Helpers for shared generic cursors, which use one list entry per concrete
// model type and resolve it through a per-family index function.

internal fun <A : Any, T : A> Cursor<T>.readProperty(
    label: String,
    ops: List<PropertyOps<A>?>,
    index: (A) -> Int,
): Any? {
    val entry = ops.getOrNull(index(current)) ?: miss(label, MissReason.NotSupportedInVersion)
    return entry.get(current)
}

@Suppress("UNCHECKED_CAST")
internal fun <A : Any, T : A> Cursor<T>.writeProperty(
    label: String,
    value: Any?,
    ops: List<PropertyOps<A>?>,
    index: (A) -> Int,
): T {
    val entry = ops.getOrNull(index(current)) ?: miss(label, MissReason.NotSupportedInVersion)
    return (entry.set(current, value) ?: miss(label, MissReason.NotSupportedInVersion)) as T
}

@Suppress("UNCHECKED_CAST")
internal fun <A : Any, T : A, F : Any> Cursor<T>.focusProperty(
    label: String,
    ops: List<PropertyOps<A>?>,
    index: (A) -> Int,
    narrow: (Any?) -> F?,
): Cursor<F> = focus(
    label,
    { parent ->
        val entry = ops.getOrNull(index(parent))
        entry?.get(parent)?.let(narrow)
    },
    { parent, value ->
        val entry = ops.getOrNull(index(parent)) ?: miss(label, MissReason.NotSupportedInVersion)
        (entry.set(parent, value) ?: miss(label, MissReason.NotSupportedInVersion)) as T
    },
    { parent ->
        val entry = ops.getOrNull(index(parent))
        if (entry == null) {
            MissReason.NotSupportedInVersion
        } else {
            entry.reason(parent) ?: defaultMissReason(entry.get(parent))
        }
    },
)

@Suppress("UNCHECKED_CAST")
internal fun <A : Any, T : A, F : Any> Cursor<T>.orCreateProperty(
    label: String,
    ops: List<PropertyOps<A>?>,
    index: (A) -> Int,
    narrow: (Any?) -> F?,
): Cursor<F> = focusOrCreate(
    label,
    { parent ->
        val entry = ops.getOrNull(index(parent))
        entry?.get(parent)?.let(narrow)
    },
    { parent, value ->
        val entry = ops.getOrNull(index(parent)) ?: miss(label, MissReason.NotSupportedInVersion)
        (entry.set(parent, value) ?: miss(label, MissReason.NotSupportedInVersion)) as T
    },
    { MissReason.NotSupportedInVersion },
    { parent ->
        val entry = ops.getOrNull(index(parent))
        entry?.create()?.let(narrow)
    },
)

@Suppress("UNCHECKED_CAST")
internal fun <A : Any, T : A, K, F : Any> Cursor<T>.mapElementProperty(
    label: String,
    key: K,
    ops: List<PropertyOps<A>?>,
    index: (A) -> Int,
    narrow: (Any?) -> F?,
): Cursor<F> = focus(
    label,
    { parent ->
        val map = ops.getOrNull(index(parent))?.get(parent) as? Map<*, *>
        map?.get(key)?.let(narrow)
    },
    { parent, value ->
        val entry = ops.getOrNull(index(parent)) ?: miss(label, MissReason.NotSupportedInVersion)
        val map = (entry.get(parent) as? Map<K, Any?>) ?: emptyMap()
        val updated = map + (key to value)
        (entry.set(parent, updated) ?: miss(label, MissReason.NotSupportedInVersion)) as T
    },
    { parent ->
        val entry = ops.getOrNull(index(parent))
        if (entry == null) {
            MissReason.NotSupportedInVersion
        } else {
            val map = entry.get(parent) as? Map<*, *>
            entry.reason(parent) ?: defaultMissReason(map?.get(key))
        }
    },
)
