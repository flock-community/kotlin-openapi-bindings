package community.flock.kotlinx.openapi.bindings.cursor

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

private data class Address(val city: String? = null, val zip: String? = null)
private data class Person(val name: String, val address: Address? = null)

private val Cursor<Person>.address: Cursor<Address>
    get() = focus(".address", { it.address }, { p, v -> p.copy(address = v) })

private val Cursor<Person>.addressOrCreate: Cursor<Address>
    get() = focusOrCreate(".address", { it.address }, { p, v -> p.copy(address = v) }) { Address() }

private val Cursor<Person>.addressOrCreateChecked: Cursor<Address>
    get() = focusOrCreate(
        ".address",
        { it.address },
        { p, v -> p.copy(address = v) },
        { parent -> if (parent.name == "blocked") MissReason.NotSupportedInVersion else MissReason.Absent },
        { parent -> if (parent.name == "blocked") null else Address() },
    )

private val Cursor<Address>.zip: Cursor<String>
    get() = focus(".zip", { it.zip }, { a, v -> a.copy(zip = v) })

private var Cursor<Address>.zipOrNull: String?
    get() = current.zip
    set(v) {
        current = current.copy(zip = v)
    }

private var Cursor<Address>.city: String?
    get() = current.city
    set(v) {
        current = current.copy(city = v)
    }

private var Cursor<Person>.name: String
    get() = current.name
    set(v) {
        current = current.copy(name = v)
    }

private data class Slot(val value: Any? = null)

private val Cursor<Slot>.valueAsAddress: Cursor<Address>
    get() = focus(
        ".value",
        { it.value as? Address },
        { h, v -> h.copy(value = v) },
    ) { parent -> if (parent.value == null) MissReason.Absent else MissReason.WrongType }

class CursorTest {

    @Test
    fun updateWritesThroughNestedCursorsAndLeavesTheReceiverUntouched() {
        val person = Person("a", Address("x"))

        val updated = person.update { address { city = "y" } }

        updated.address?.city shouldBe "y"
        person.address?.city shouldBe "x"
        (updated === person) shouldBe false
    }

    @Test
    fun aMissingIntermediateThrowsWithTheFullPath() {
        shouldThrow<UpdateMiss> {
            Person("a").update { address { city = "y" } }
        }.path shouldBe ".address"
    }

    @Test
    fun tryUpdateReportsAMissAndDiscardsEarlierWrites() {
        val person = Person("a", Address("x"))

        val result = person.tryUpdate {
            name = "b"
            address { zip.current = "1" }
        }

        val miss = (result as? UpdateResult.Missed)?.miss
        miss?.reason shouldBe MissReason.Absent
        miss?.path shouldBe ".address.zip"
        person.name shouldBe "a"
    }

    @Test
    fun interleavedWritesThroughABoundCursorAllSurvive() {
        val person = Person("a", Address("x"))

        val updated = person.update {
            val addr = address
            addr.city = "y"
            name = "b"
            addr.zipOrNull = "1"
        }

        updated.name shouldBe "b"
        updated.address?.city shouldBe "y"
        updated.address?.zip shouldBe "1"
    }

    @Test
    fun invokeScopesSeveralEdits() {
        val updated = Person("a", Address("x")).update {
            address {
                city = "y"
                zipOrNull = "1"
            }
        }

        updated.address?.city shouldBe "y"
        updated.address?.zip shouldBe "1"
    }

    @Test
    fun aReasonFunctionReportsAbsentForANullFieldAndWrongTypeForAPresentMismatch() {
        val absent = Slot().tryUpdate { valueAsAddress { city = "y" } }
        ((absent as UpdateResult.Missed).miss.reason) shouldBe MissReason.Absent

        val wrongType = Slot("not an address").tryUpdate { valueAsAddress { city = "y" } }
        ((wrongType as UpdateResult.Missed).miss.reason) shouldBe MissReason.WrongType
    }

    @Test
    fun updateResultSugar() {
        val updated = Person("a").tryUpdate { name = "b" }
        updated.valueOrNull()?.name shouldBe "b"
        updated.valueOrThrow().name shouldBe "b"
        updated.fold({ it.name }, { "miss" }) shouldBe "b"

        val missed = Person("a").tryUpdate { address { city = "y" } }
        missed.valueOrNull() shouldBe null
        shouldThrow<UpdateMiss> { missed.valueOrThrow() }.path shouldBe ".address"
        missed.fold({ "updated" }, { "${it.reason}" }) shouldBe "Absent"
    }

    @Test
    fun focusOrCreateCreatesAMissingValue() {
        val created = Person("a").update { addressOrCreate { city = "y" } }
        created.address?.city shouldBe "y"

        // Reading through an OrCreate cursor also creates the value.
        Person("a").update { addressOrCreate.current }.address shouldBe Address()
    }

    @Test
    fun focusOrCreateCanDependOnTheParentAndReportAnUnsupportedVersion() {
        val created = Person("a").update { addressOrCreateChecked { city = "y" } }
        created.address?.city shouldBe "y"

        val miss = (Person("blocked").tryUpdate { addressOrCreateChecked { city = "y" } } as UpdateResult.Missed).miss
        miss.path shouldBe ".address"
        miss.reason shouldBe MissReason.NotSupportedInVersion
    }

    @Test
    fun currentOrNullReturnsNullInsteadOfThrowing() {
        val person = Person("a")

        val result = person.update {
            address.currentOrNull() shouldBe null
        }

        result shouldBe person
    }
}
