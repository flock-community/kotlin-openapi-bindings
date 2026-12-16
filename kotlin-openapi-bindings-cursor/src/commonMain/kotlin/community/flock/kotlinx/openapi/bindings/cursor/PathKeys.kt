package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.Path

operator fun <V> Cursor<Map<Path, V>>.get(key: String): Cursor<V> = focus("[$key]", { it[Path(key)] }, { map, value -> map + (Path(key) to value) })

fun <V> Cursor<Map<Path, V>>.put(key: String, value: V) {
    current = current + (Path(key) to value)
}

fun <V> Cursor<Map<Path, V>>.remove(key: String) {
    current = current - Path(key)
}
