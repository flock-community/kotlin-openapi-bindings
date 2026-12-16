package community.flock.kotlinx.openapi.bindings.cursor

/**
 * Focuses the value at [key]. A missing key and a present `null` value are both
 * a [MissReason.Absent] miss; use [put] to write a null-valued element.
 */
operator fun <K, V> Cursor<Map<K, V>>.get(key: K): Cursor<V> = focus("[$key]", { it[key] }, { map, value -> map + (key to value) })

/** Creates or replaces [key]. This is the explicit creation path. */
fun <K, V> Cursor<Map<K, V>>.put(key: K, value: V) {
    current = current + (key to value)
}

/** Removes [key]; a missing key is ignored. */
fun <K, V> Cursor<Map<K, V>>.remove(key: K) {
    current = current - key
}

/**
 * Focuses the element at [index]. An out-of-range index and a present `null`
 * value are both a [MissReason.Absent] miss; use the container's `OrNull`
 * accessor to replace the whole list with a null-valued element.
 */
operator fun <T> Cursor<List<T>>.get(index: Int): Cursor<T> = focus(
    "[$index]",
    { it.getOrNull(index) },
    { list, value -> list.toMutableList().also { it[index] = value } },
)

/** Appends [value]. */
fun <T> Cursor<List<T>>.add(value: T) {
    current = current + value
}
