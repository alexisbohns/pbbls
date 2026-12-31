package app.pbbls.android.features.path.kept

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

// The kept page's rules, those of `apps/web/lib/record/{kept,save-queue}.ts`.

/** What the kept page offers next, in this order. */
enum class KeptDoor { PEOPLE, PEBBLE, VOICE }

/** A door whose answer exists is not shown, nor the voice's on a phone that cannot record one. */
fun keptDoors(
    moment: MomentDetail,
    canRecord: Boolean,
): List<KeptDoor> =
    buildList {
        if (moment.people.isEmpty()) add(KeptDoor.PEOPLE)
        if (moment.pebble == null) add(KeptDoor.PEBBLE)
        if (canRecord && moment.voice == null) add(KeptDoor.VOICE)
    }

/** The fields of a moment kept at once, as they stand on screen. */
@Immutable
data class KeptFields(
    val name: String,
    val description: String,
    val happenedAt: OffsetDateTime,
) {
    companion object {
        fun of(moment: MomentDetail) = KeptFields(moment.name.orEmpty(), moment.description.orEmpty(), moment.happenedAt)
    }
}

/** What the server holds, as far as is known: null is unknown, an empty text is none. */
private data class HeldFields(
    val name: String?,
    val description: String?,
    val happenedAt: OffsetDateTime?,
) {
    constructor(fields: KeptFields) : this(fields.name, fields.description, fields.happenedAt)

    fun hasName(typed: KeptFields) = name?.trim() == typed.name.trim()

    fun hasDescription(typed: KeptFields) = description?.trim() == typed.description.trim()

    fun hasDate(typed: KeptFields) = happenedAt?.toEpochSecond() == typed.happenedAt.toEpochSecond()

    fun holds(typed: KeptFields) = hasName(typed) && hasDescription(typed) && hasDate(typed)
}

/**
 * What of the fields may be on the server because of this phone: the value typed over, and those sent since without an
 * answer. A page that comes back after a kill knows by it what another device wrote.
 */
data class OwnFields(
    val names: List<String>,
    val descriptions: List<String>,
    /** Epoch seconds. */
    val dates: List<Long>,
) {
    constructor(fields: KeptFields) :
        this(listOf(fields.name.trim()), listOf(fields.description.trim()), listOf(fields.happenedAt.toEpochSecond()))

    /** With what [payload] sends of them. */
    fun with(payload: MomentSavePayload) =
        OwnFields(
            names = (names + listOfNotNull(payload.name)).distinct(),
            descriptions = (descriptions + listOfNotNull(payload.description)).distinct(),
            dates = (dates + listOfNotNull(payload.happenedAt?.toEpochSecond())).distinct(),
        )

    /** Once [payload] is saved: of what it sent, nothing else can be there. */
    fun saved(payload: MomentSavePayload) =
        OwnFields(
            names = payload.name?.let(::listOf) ?: names,
            descriptions = payload.description?.let(::listOf) ?: descriptions,
            dates = payload.happenedAt?.let { listOf(it.toEpochSecond()) } ?: dates,
        )
}

/**
 * [fresh], but for what an earlier process had typed (null: nothing) over a value of its [own] that is still there. Any
 * other value is another device's, and newer: the text may have been saved before the process went, and changed since.
 */
fun restoredFields(
    fresh: KeptFields,
    name: String?,
    description: String?,
    happenedAt: OffsetDateTime?,
    own: OwnFields,
) = KeptFields(
    name = name?.takeIf { fresh.name.trim() in own.names } ?: fresh.name,
    description = description?.takeIf { fresh.description.trim() in own.descriptions } ?: fresh.description,
    happenedAt = happenedAt?.takeIf { fresh.happenedAt.toEpochSecond() in own.dates } ?: fresh.happenedAt,
)

private fun changesOf(
    momentId: String,
    held: HeldFields,
    typed: KeptFields,
): MomentSavePayload? {
    if (held.holds(typed)) return null
    return MomentSavePayload(
        id = momentId.lowercase(),
        name = typed.name.trim().takeUnless { held.hasName(typed) },
        description = typed.description.trim().takeUnless { held.hasDescription(typed) },
        happenedAt = typed.happenedAt.truncatedTo(ChronoUnit.SECONDS).takeUnless { held.hasDate(typed) },
    )
}

/** Without a photo or a voice, a moment needs its name. */
private fun empties(
    typed: KeptFields,
    hasMedia: Boolean,
) = !hasMedia && typed.name.isBlank()

private val MomentDetail.hasMedia: Boolean get() = snaps.isNotEmpty() || voice != null

/**
 * Only what changed, so a field left alone here never undoes another device's edit; no `snaps` nor `voice` key, so both
 * stay. Null when nothing changed, or when it would empty the moment.
 */
fun keptFieldsPayload(
    held: MomentDetail,
    typed: KeptFields,
): MomentSavePayload? = changesOf(held.id, HeldFields(KeptFields.of(held)), typed).takeUnless { empties(typed, held.hasMedia) }

/** The text would leave the moment with nothing: said here, as the server's `moment_empty` would be. */
class EmptyMomentException : Exception("the moment would be empty")

/**
 * Saves the fields against what this page last saved or read. While a save has no answer, what it sent is unknown, so it
 * is sent again even if the text is set back. [hasMedia] is read at each save: a voice may come while the page is open.
 */
class KeptFieldsSaver(
    private val momentId: String,
    held: KeptFields,
    private val hasMedia: () -> Boolean,
    private val send: suspend (MomentSavePayload) -> Unit,
) {
    private var held = HeldFields(held)

    /** What the server may hold that came from here, or was typed over here. */
    var own = OwnFields(held)
        private set

    /** Moves as a save leaves and as it lands: a read that crossed one says nothing of the fields. */
    var turn = 0
        private set

    /** What of [typed] the server is not known to hold; null when it holds it all. */
    fun changes(typed: KeptFields): MomentSavePayload? = changesOf(momentId, held, typed)

    suspend fun save(typed: KeptFields) {
        val payload = changes(typed) ?: return
        if (empties(typed, hasMedia())) throw EmptyMomentException()
        held =
            HeldFields(
                name = held.name.takeIf { payload.name == null },
                description = held.description.takeIf { payload.description == null },
                happenedAt = held.happenedAt.takeIf { payload.happenedAt == null },
            )
        own = own.with(payload)
        turn += 1
        send(payload)
        turn += 1
        own = own.saved(payload)
        // Only what was sent: a read meanwhile may have brought the rest from another device.
        held =
            HeldFields(
                name = if (payload.name != null) typed.name else held.name,
                description = if (payload.description != null) typed.description else held.description,
                happenedAt = if (payload.happenedAt != null) typed.happenedAt else held.happenedAt,
            )
    }

    /**
     * [fresh] is the moment as just read: a field left alone here takes its value, one typed here or whose save has no
     * answer keeps [typed]'s. Either way what the server holds is known again.
     */
    fun merge(
        typed: KeptFields,
        fresh: KeptFields,
    ): KeptFields {
        val merged =
            KeptFields(
                name = merged(typed.name, fresh.name, isHeld = held.hasName(typed)),
                description = merged(typed.description, fresh.description, isHeld = held.hasDescription(typed)),
                happenedAt = if (held.hasDate(typed)) fresh.happenedAt else typed.happenedAt,
            )
        held = HeldFields(fresh)
        own = OwnFields(fresh)
        return merged
    }
}

/** A space at the end is being typed over: the same text once trimmed is left as it is on screen. */
private fun merged(
    typed: String,
    fresh: String,
    isHeld: Boolean,
) = if (isHeld && typed.trim() != fresh.trim()) fresh else typed

/** Saves one after another; what is typed meanwhile goes next, and only the last of it. Main thread only. */
class SaveQueue<T : Any>(
    private val scope: CoroutineScope,
    private val save: suspend (T) -> Unit,
) {
    private var unsaved: T? = null
    private var running: Deferred<Boolean>? = null
    private var isRunning = false

    /** What is on screen, for the next flush. */
    fun edit(draft: T) {
        unsaved = draft
    }

    /** True once the last edit is saved. False when its save failed: it stays, for a flush to try again. */
    suspend fun flush(): Boolean = start()?.await() ?: true

    /** [flush] without waiting. The first save has left when this returns, and outlives the page: the app may be going. */
    fun start(): Deferred<Boolean>? {
        if (isRunning) return running
        if (unsaved == null) return null
        isRunning = true
        return scope
            .async(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { run() } }
            .also { running = it }
    }

    private suspend fun run(): Boolean {
        var saved = true
        try {
            while (true) {
                val sending = unsaved ?: break
                unsaved = null
                saved = false
                try {
                    saved = runCatchingCancellable { save(sending) }.isSuccess
                } finally {
                    if (!saved && unsaved == null) unsaved = sending
                }
                if (!saved && unsaved === sending) break
            }
        } finally {
            // Before anything else runs: a text typed from here on starts a flush of its own.
            isRunning = false
        }
        return saved
    }
}
