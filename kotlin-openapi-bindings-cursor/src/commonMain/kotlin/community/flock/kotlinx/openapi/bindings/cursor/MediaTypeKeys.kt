package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.MediaType

operator fun <V> Cursor<Map<MediaType, V>>.get(key: String): Cursor<V> = focus("[$key]", { it[MediaType(key)] }, { map, value -> map + (MediaType(key) to value) })

fun <V> Cursor<Map<MediaType, V>>.put(key: String, value: V) {
    current = current + (MediaType(key) to value)
}

fun <V> Cursor<Map<MediaType, V>>.remove(key: String) {
    current = current - MediaType(key)
}
