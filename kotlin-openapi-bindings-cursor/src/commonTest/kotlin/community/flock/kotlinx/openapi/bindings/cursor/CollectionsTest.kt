package community.flock.kotlinx.openapi.bindings.cursor

import community.flock.kotlinx.openapi.bindings.Path
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

private data class Holder(
    val map: Map<String, Int>? = null,
    val list: List<Int>? = null,
    val paths: Map<Path, Int>? = null,
)

private val Cursor<Holder>.map: Cursor<Map<String, Int>>
    get() = focus(".map", { it.map }, { h, v -> h.copy(map = v) })

private val Cursor<Holder>.list: Cursor<List<Int>>
    get() = focus(".list", { it.list }, { h, v -> h.copy(list = v) })

private val Cursor<Holder>.paths: Cursor<Map<Path, Int>>
    get() = focus(".paths", { it.paths }, { h, v -> h.copy(paths = v) })

private data class NullableHolder(
    val map: Map<String, Int?>? = null,
    val list: List<String?>? = null,
)

private val Cursor<NullableHolder>.nullableMap: Cursor<Map<String, Int?>>
    get() = focus(".map", { it.map }, { h, v -> h.copy(map = v) })

private val Cursor<NullableHolder>.nullableList: Cursor<List<String?>>
    get() = focus(".list", { it.list }, { h, v -> h.copy(list = v) })

private var Cursor<NullableHolder>.nullableMapOrNull: Map<String, Int?>?
    get() = current.map
    set(v) {
        current = current.copy(map = v)
    }

private var Cursor<NullableHolder>.nullableListOrNull: List<String?>?
    get() = current.list
    set(v) {
        current = current.copy(list = v)
    }

class CollectionsTest {

    @Test
    fun mapGetFocusesAnExistingValue() {
        Holder(map = mapOf("a" to 1)).update { map["a"].current shouldBe 1 }
    }

    @Test
    fun mapGetMissesOnAnAbsentKey() {
        val miss = (Holder(map = emptyMap()).tryUpdate { map["missing"].current } as? UpdateResult.Missed)?.miss
        miss?.path shouldBe ".map[missing]"
        miss?.reason shouldBe MissReason.Absent
    }

    @Test
    fun putAndRemoveReplaceTheMapAndLeaveTheReceiverUntouched() {
        val holder = Holder(map = mapOf("a" to 1))

        val put = holder.update { map.put("b", 2) }
        put.map shouldBe mapOf("a" to 1, "b" to 2)

        val removed = holder.update { map.remove("a") }
        removed.map shouldBe emptyMap()
        holder.map shouldBe mapOf("a" to 1)
    }

    @Test
    fun listGetFocusesAnElementAndMissesOutOfRange() {
        Holder(list = listOf(1, 2)).update { list[1].current shouldBe 2 }

        val miss = (Holder(list = listOf(1)).tryUpdate { list[3].current } as? UpdateResult.Missed)?.miss
        miss?.path shouldBe ".list[3]"
    }

    @Test
    fun addAppendsToAList() {
        Holder(list = listOf(1)).update { list.add(2) }.list shouldBe listOf(1, 2)
    }

    @Test
    fun valueClassMapKeysAcceptStrings() {
        val holder = Holder(paths = mapOf(Path("/pets") to 1))

        holder.update { paths["/pets"].current shouldBe 1 }

        val put = holder.update { paths.put("/new", 2) }
        put.paths shouldBe mapOf(Path("/pets") to 1, Path("/new") to 2)

        val removed = holder.update { paths.remove("/pets") }
        removed.paths shouldBe emptyMap()
    }

    @Test
    fun aMissingMapIsAMissNotAnEmptyMap() {
        shouldThrow<UpdateMiss> { Holder().update { map.put("a", 1) } }.path shouldBe ".map"
    }

    @Test
    fun presentNullElementsAreAbsentAndTheContainerCanBeReplaced() {
        val holder = NullableHolder(map = mapOf("a" to null), list = listOf(null))

        val mapMiss = (holder.tryUpdate { nullableMap["a"].current } as? UpdateResult.Missed)?.miss
        mapMiss?.path shouldBe ".map[a]"
        mapMiss?.reason shouldBe MissReason.Absent

        val listMiss = (holder.tryUpdate { nullableList[0].current } as? UpdateResult.Missed)?.miss
        listMiss?.path shouldBe ".list[0]"
        listMiss?.reason shouldBe MissReason.Absent

        holder.update { nullableMapOrNull = mapOf("a" to 1) }.map shouldBe mapOf("a" to 1)
        holder.update { nullableListOrNull = listOf("x") }.list shouldBe listOf("x")
    }
}
