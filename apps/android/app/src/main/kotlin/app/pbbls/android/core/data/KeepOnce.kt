package app.pbbls.android.core.data

import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.WholeSecondTimestampSerializer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "keep-once"

/**
 * What a save that got no answer sent, as much of it as finds the moment it may have made. [happenedAt] is as it was
 * sent: whole seconds, UTC. [momentId] is that moment once a look-up has found it, and then the only thing that counts:
 * a later save may have changed all the rest. Serializable, so a form can hold it through a process death.
 */
@Serializable
data class UnansweredSave(
    val snapId: String?,
    val voiceId: String?,
    val name: String?,
    val description: String?,
    val happenedAt: String,
    val momentId: String? = null,
)

/** Nobody could tell whether the moment is there, so nothing more was sent. Never a refusal, whatever [cause] says. */
class SaveUnchecked(
    cause: Throwable,
) : Exception(cause)

/** Another payload's save is running: this one was not sent, so its words must not be taken for saved. */
class StillSaving : Exception("another save of this moment is running")

/**
 * Keeps one new moment once, whatever the network does (F5, iOS `KeepOnce`). `save_moment` takes no new id from the
 * phone, so a save whose answer was lost is remembered, and the next one first looks for the moment it may have made:
 * by its photo's id, else its voice's, else by exactly what it wrote ([lostMoment]). Found, that moment is updated with
 * what the form says now; not found, the save is an ordinary one; if the look-up fails, nothing is sent
 * ([SaveUnchecked]). A photo or voice id that is taken ([DataError.Duplicate]) leads to its moment the same way.
 *
 * One instance per moment being written: what it remembers belongs to that moment, and would send the next one's photo
 * and words over it. A payload that carries an id is the same moment however often it is sent, and goes straight through.
 *
 * Never two saves at once. While one is running, the same payload again (a second tap) sends nothing and gets its
 * answer; any other one throws [StillSaving].
 *
 * [unanswered] is what an earlier process remembered, and [onUnanswered] is told each time it changes: before a save
 * with a photo or a voice is sent ([isToldBeforeSending]), once its moment is found, and null when a save is answered.
 * A form that writes it down at once can be killed at any point of such a save, and still finds the moment. A retry
 * under way never drops what is remembered: it replaces it only when a look-up has found no moment for it.
 *
 * **Limits, the first and the last kept on purpose, as on iOS:**
 * - If a save never reached the server, and a bare moment with the same name, the same second and the same words exists
 *   already (nothing added, nobody noted, still at Me), the retry reuses that moment instead of making its twin. Nothing
 *   the server answers tells the two apart.
 * - A lost save that lands after the look-up said "not found" makes two moments. The same race exists for a discarded
 *   file: read as unused and deleted, then named by a save that lands late ([discardUnused]).
 * - A save with a name and no photo or voice, killed before its answer, or answered while the app is in the background
 *   and then killed: the restored draft does not know it was sent, and Keep makes a second moment.
 *
 * Main thread only.
 */
class KeepOnce(
    private val writes: MomentWriteServicing,
    private val reads: MomentReadServicing,
    unanswered: UnansweredSave? = null,
    private val onUnanswered: (UnansweredSave?) -> Unit = {},
) {
    /** The moment an earlier save made. */
    private data class Kept(
        val id: String,
        /** The photos it holds; null when unsure, and the next save then says. */
        val snapIds: List<String>?,
        /** Whether it holds a voice, or may. */
        val hasVoice: Boolean,
    )

    private class InFlight(
        val payload: MomentSavePayload,
        val answer: CompletableDeferred<Result<String>> = CompletableDeferred(),
    )

    /** The save to look for before the next one: sent with no answer yet, or none that came. */
    private var lost: UnansweredSave? = unanswered

    /** The moment of [lost], once found. */
    private var kept: Kept? = null
    private var inFlight: InFlight? = null

    /** `save_moment`, once per moment; the moment's id. Throws what the write threw, [SaveUnchecked] or [StillSaving]. */
    suspend fun save(payload: MomentSavePayload): String {
        if (payload.id != null) return writes.saveMoment(payload)
        inFlight?.let { running ->
            if (running.payload != payload) throw StillSaving()
            return running.answer.await().getOrThrow()
        }
        val mine = InFlight(payload)
        inFlight = mine
        val result = runCatching { saveNew(payload) }
        // Before the answer is given, so whoever waits for it can save again.
        inFlight = null
        val error = result.exceptionOrNull()
        // Whoever waits was not cancelled itself, and nobody knows whether this one landed.
        mine.answer.complete(if (error is CancellationException) Result.failure(SaveUnchecked(error)) else result)
        return result.getOrThrow()
    }

    private suspend fun saveNew(payload: MomentSavePayload): String {
        val earlier = kept ?: lost?.let { save -> checked { find(save) } }
        if (earlier != null) return saveOnto(payload, earlier)
        val mine = payload.unanswered()
        // An older save looked for in vain is replaced here, or stays until this one is answered.
        if (isToldBeforeSending(mine)) remember(mine)
        return try {
            writes.saveMoment(payload).also { settled() }
        } catch (e: Throwable) {
            when {
                e is CancellationException -> remember(mine)
                e.toDataError() == DataError.Duplicate -> return saveOnto(payload, taken(mine) ?: throw e)
                e.isRefusal() -> settled()
                else -> remember(mine)
            }
            throw e
        }
    }

    /**
     * The moment that holds the photo or the voice of a refused [save]; null when none does. Remembered until the
     * look-up answers, or the photo could change before then.
     */
    private suspend fun taken(save: UnansweredSave): Kept? {
        val hasMedia = save.snapId != null || save.voiceId != null
        if (hasMedia) remember(save)
        val found = if (hasMedia) checked { findByMedia(save) } else null
        if (found == null) settled()
        // Not by its photo: what that moment shows is unknown.
        return if (found?.snapIds?.isEmpty() == true) found.copy(snapIds = null) else found
    }

    /** The words may have changed since the lost answer, and so may the photo and the voice: the moment ends as [payload] says. */
    private suspend fun saveOnto(
        payload: MomentSavePayload,
        moment: Kept,
    ): String {
        kept = moment
        lost?.let { remember(it.copy(momentId = moment.id)) }
        val snaps = payload.snaps.orEmpty()
        val update =
            payload.copy(
                id = moment.id,
                // "" clears; an absent key would keep the old words.
                name = payload.name.orEmpty(),
                description = payload.description.orEmpty(),
                // The photo that moment is known to hold is not sent again.
                snaps = snaps.takeUnless { sent -> sent.map { it.id } == moment.snapIds },
                removeVoice = if (payload.voice == null && moment.hasVoice) true else payload.removeVoice,
            )
        return try {
            writes.saveMoment(update).also { settled() }
        } catch (e: Throwable) {
            when {
                e is CancellationException || !e.isRefusal() ->
                    kept =
                        moment.copy(
                            snapIds = if (update.snaps == null) moment.snapIds else null,
                            hasVoice = moment.hasVoice || payload.voice != null,
                        )
                // Deleted meanwhile: nothing left to double.
                e.toDataError() == DataError.NotFound -> settled()
            }
            throw e
        }
    }

    private fun settled() {
        kept = null
        remember(null)
    }

    private fun remember(save: UnansweredSave?) {
        if (save == lost) return
        lost = save
        onUnanswered(save)
    }

    /**
     * Whether a save is remembered before it is sent, so that a kill before its answer leaves the memory behind. A name
     * alone is not, on both phones, until the maintainer settles it: return true to lift that limit.
     */
    private fun isToldBeforeSending(save: UnansweredSave): Boolean = save.snapId != null || save.voiceId != null

    // ---- Finding it ----

    private suspend fun checked(find: suspend () -> Kept?): Kept? =
        runCatchingCancellable { find() }.getOrElse {
            Log.e(TAG, "looking for a kept moment failed; nothing sent", it)
            throw SaveUnchecked(it)
        }

    private suspend fun find(save: UnansweredSave): Kept? {
        // What it holds by now is unknown, so the save says all of it.
        save.momentId?.let { return Kept(it, snapIds = null, hasVoice = true) }
        if (save.snapId != null || save.voiceId != null) return findByMedia(save)
        val name = save.name?.trim()?.ifEmpty { null } ?: return null
        if (save.happenedAt.isEmpty()) return null
        val rows = reads.momentsNamed(name, WholeSecondTimestampSerializer.parse(save.happenedAt))
        return lostMoment(save, rows)?.let { Kept(it, snapIds = emptyList(), hasVoice = false) }
    }

    private suspend fun findByMedia(save: UnansweredSave): Kept? {
        val hasVoice = save.voiceId != null
        save.snapId?.let { snapId ->
            reads.momentIdOfSnap(snapId)?.let { return Kept(it, listOf(snapId), hasVoice) }
        }
        val moment = save.voiceId?.let { reads.momentIdOfVoice(it) } ?: return null
        // A photo that did not lead here is not on this moment, but another may be.
        return Kept(moment, snapIds = if (save.snapId == null) emptyList() else null, hasVoice = true)
    }

    private fun MomentSavePayload.unanswered() =
        UnansweredSave(
            snapId = snaps?.firstOrNull()?.id,
            voiceId = voice?.id,
            name = name,
            description = description,
            happenedAt = happenedAt?.let(WholeSecondTimestampSerializer::encode).orEmpty(),
        )
}

/**
 * The moment a lost save with neither a photo nor a voice made, and no other: exactly what that save writes, untouched
 * since. Two moments can share a name and a minute, and new words must never land on the older one, or show to whoever
 * sees it. What a row does not say counts against it. Several: the newest. Pure.
 */
fun lostMoment(
    save: UnansweredSave,
    among: List<MomentDetail>,
): String? {
    val name = save.name?.trim()?.ifEmpty { null } ?: return null
    return among
        .filter { row ->
            row.name?.trim() == name &&
                WholeSecondTimestampSerializer.encode(row.happenedAt) == save.happenedAt &&
                row.description.orEmpty() == save.description.orEmpty() &&
                row.snaps.isEmpty() &&
                row.voice == null &&
                row.pebble == null &&
                row.souls?.isEmpty() == true &&
                row.sharing?.level == MomentAudience.SECRET
        }.maxByOrNull { it.createdAt.toInstant() }
        ?.id
}

/** What became of an uploaded photo or voice the form no longer wants. */
enum class Discarded {
    REMOVED,

    /** A moment holds it: its save landed, whatever the phone was told. */
    IN_USE,

    /** The read or the removal failed. The files stay, for the orphan sweep. */
    UNKNOWN,
}

/**
 * Deletes an upload only once a read shows no row uses it (F5). [owner] is the moment that holds it, null for none, and
 * must throw when it cannot tell; [deleteFiles] throws when it fails. This never throws, but lets cancellation through.
 */
suspend fun discardUnused(
    owner: suspend () -> String?,
    deleteFiles: suspend () -> Unit,
): Discarded =
    runCatchingCancellable {
        if (owner() != null) {
            Log.i(TAG, "discard: a moment uses these files, kept")
            Discarded.IN_USE
        } else {
            deleteFiles()
            Discarded.REMOVED
        }
    }.getOrElse {
        Log.e(TAG, "discard failed, the files stay", it)
        Discarded.UNKNOWN
    }
