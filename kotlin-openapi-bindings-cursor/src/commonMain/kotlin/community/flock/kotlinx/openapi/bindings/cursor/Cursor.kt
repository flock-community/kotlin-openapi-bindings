package community.flock.kotlinx.openapi.bindings.cursor

/** Why a cursor step could not read or write a value. */
enum class MissReason {
    /** The target value is missing or `null`. */
    Absent,

    /** A `$ref` was found where a concrete value was required. */
    IsReference,

    /** A `vNN` prism was used on a value of a different concrete version. */
    WrongVersion,

    /** The value is a different union member than the narrowed type. */
    WrongType,

    /** The property is not available on the document's concrete version. */
    NotSupportedInVersion,
}

/**
 * Thrown when navigation inside [update] reaches a step that has no value.
 *
 * [path] is the chain of labels from the root, for example
 * `.paths[/pets].post.requestBody`.
 */
class UpdateMiss(
    val path: String,
    val reason: MissReason,
) : RuntimeException("$reason at $path")

/** Result of [tryUpdate]: either the updated value or the first miss. */
sealed interface UpdateResult<out A> {

    data class Updated<A>(val value: A) : UpdateResult<A>

    data class Missed(val miss: UpdateMiss) : UpdateResult<Nothing>
}

/**
 * A read/write focus into an immutable value.
 *
 * Every write rebuilds from the root, so several writes through the same cursor
 * (or through cursors derived from it) accumulate instead of overwriting each
 * other. Cursors are cheap and single-threaded; they must not escape the block
 * that created them.
 */
class Cursor<A>(
    private val readRoot: () -> A,
    private val writeRoot: (A) -> Unit,
    private val path: String,
) {

    var current: A
        get() = readRoot()
        set(value) = writeRoot(value)

    /**
     * Narrows this cursor to [B].
     *
     * [get] returning `null` is reported as [UpdateMiss] with [reason] and the
     * label appended to the path. [set] rebuilds the parent from the current
     * root, so it must return a new parent value.
     */
    fun <B> focus(
        label: String,
        get: (A) -> B?,
        set: (A, B) -> A,
        reason: MissReason = MissReason.Absent,
    ): Cursor<B> = focus(label, get, set) { reason }

    /**
     * Narrows this cursor to [B], deriving the miss [reason] from the parent.
     *
     * Use this overload when `null` from [get] has more than one cause, for
     * example an absent property (`Absent`) versus a `$ref` or a different
     * union member (`IsReference` / `WrongType`).
     */
    fun <B> focus(
        label: String,
        get: (A) -> B?,
        set: (A, B) -> A,
        reason: (A) -> MissReason,
    ): Cursor<B> = Cursor(
        readRoot = {
            val parent = readRoot()
            get(parent) ?: throw UpdateMiss(path + label, reason(parent))
        },
        writeRoot = { b ->
            val parent = readRoot()
            get(parent) ?: throw UpdateMiss(path + label, reason(parent))
            writeRoot(set(parent, b))
        },
        path = path + label,
    )

    /**
     * Like [focus], but a missing value is created with [create] and written to
     * the parent instead of reported. The creation happens on first read (or on
     * a write to a missing value), so a block always sees a concrete value.
     */
    fun <B> focusOrCreate(
        label: String,
        get: (A) -> B?,
        set: (A, B) -> A,
        create: () -> B,
    ): Cursor<B> = Cursor(
        readRoot = {
            val parent = readRoot()
            get(parent) ?: create().also { writeRoot(set(parent, it)) }
        },
        writeRoot = { b ->
            val parent = readRoot()
            if (get(parent) == null) writeRoot(set(parent, create()))
            writeRoot(set(readRoot(), b))
        },
        path = path + label,
    )

    /**
     * Like the other [focusOrCreate], but [create] sees the concrete parent so
     * it can build the right concrete model variant, and returns `null` when the
     * property cannot be created on this parent; that is reported with
     * [reason] at this step's path.
     */
    fun <B> focusOrCreate(
        label: String,
        get: (A) -> B?,
        set: (A, B) -> A,
        reason: (A) -> MissReason,
        create: (A) -> B?,
    ): Cursor<B> = Cursor(
        readRoot = {
            val parent = readRoot()
            get(parent) ?: (create(parent) ?: throw UpdateMiss(path + label, reason(parent)))
                .also { writeRoot(set(parent, it)) }
        },
        writeRoot = { b ->
            val parent = readRoot()
            if (get(parent) == null) {
                val created = create(parent) ?: throw UpdateMiss(path + label, reason(parent))
                writeRoot(set(parent, created))
            }
            writeRoot(set(readRoot(), b))
        },
        path = path + label,
    )

    /** Throws an [UpdateMiss] at this cursor's path plus [label]. */
    fun miss(label: String, reason: MissReason): Nothing = throw UpdateMiss(path + label, reason)

    /** Returns [current] or `null` when this cursor misses, instead of throwing. */
    fun currentOrNull(): A? = runCatching { current }.getOrNull()
}

/** Scopes several edits on one cursor; sugar for `block()`. */
inline operator fun <A> Cursor<A>.invoke(block: Cursor<A>.() -> Unit) {
    block()
}

/**
 * Returns a copy of this value with the edits from [block] applied.
 *
 * Throws [UpdateMiss] on the first step that has no value. Nothing is written
 * back in that case, so the receiver is never partially updated.
 */
inline fun <Root> Root.update(block: Cursor<Root>.() -> Unit): Root {
    var root: Root = this
    Cursor({ root }, { root = it }, "").block()
    return root
}

/**
 * Like [update], but returns [UpdateResult.Missed] instead of throwing.
 *
 * On a miss the local copy is discarded, so the receiver is untouched.
 */
inline fun <Root> Root.tryUpdate(block: Cursor<Root>.() -> Unit): UpdateResult<Root> {
    var root: Root = this
    return try {
        Cursor({ root }, { root = it }, "").block()
        UpdateResult.Updated(root)
    } catch (miss: UpdateMiss) {
        UpdateResult.Missed(miss)
    }
}

/** The updated value, or `null` after a miss. */
fun <A> UpdateResult<A>.valueOrNull(): A? = when (this) {
    is UpdateResult.Updated -> value
    is UpdateResult.Missed -> null
}

/** The updated value, or the [UpdateMiss] thrown. */
fun <A> UpdateResult<A>.valueOrThrow(): A = when (this) {
    is UpdateResult.Updated -> value
    is UpdateResult.Missed -> throw miss
}

/** Collapses both outcomes into one value. */
inline fun <A, B> UpdateResult<A>.fold(
    onUpdated: (A) -> B,
    onMissed: (UpdateMiss) -> B,
): B = when (this) {
    is UpdateResult.Updated -> onUpdated(value)
    is UpdateResult.Missed -> onMissed(miss)
}
