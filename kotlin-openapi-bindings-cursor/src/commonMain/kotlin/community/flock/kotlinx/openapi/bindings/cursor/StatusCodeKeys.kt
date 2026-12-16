package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.StatusCode

operator fun <V> Cursor<Map<StatusCode, V>>.get(key: String): Cursor<V> = focus("[$key]", { it[StatusCode(key)] }, { map, value -> map + (StatusCode(key) to value) })

fun <V> Cursor<Map<StatusCode, V>>.put(key: String, value: V) {
    current = current + (StatusCode(key) to value)
}

fun <V> Cursor<Map<StatusCode, V>>.remove(key: String) {
    current = current - StatusCode(key)
}
